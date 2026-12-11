from dataclasses import dataclass
import io
import logging
from pathlib import Path
import re
import shutil
from typing import Iterable, List, Optional, Tuple
import unicodedata

from charset_normalizer import from_path
from docx import Document as DocxDocument
from docx.oxml.table import CT_Tbl
from docx.oxml.text.paragraph import CT_P
from docx.table import Table
from docx.text.paragraph import Paragraph
from google.genai import types
import pymupdf as fitz
from pptx import Presentation

from app.core.config import settings
from app.services.embedding_service import generate_content_with_retry

logger = logging.getLogger(__name__)

SUPPORTED_TYPES = {"PDF", "DOCX", "PPTX", "TXT"}
BULLET_PATTERN = re.compile(r"^[ \t]*[⚫❖▪•\uf0b7\uf076\uf0a7\u25cf\u25aa]\s*", re.MULTILINE)
ZERO_WIDTH_PATTERN = re.compile(r"[\u200b\u200c\u200d\ufeff]")


@dataclass
class ExtractedPage:
    page_number: int
    text: str
    section_title: Optional[str] = None


@dataclass
class TextChunkData:
    chunk_index: int
    page_number: int
    content: str
    section_title: Optional[str] = None


def clean_vietnamese_text(raw_text: str) -> str:
    if not raw_text:
        return ""
    text = unicodedata.normalize("NFC", raw_text)
    text = (
        text.replace("\x00", " ")
        .replace("\u00a0", " ")
        .replace("\r\n", "\n")
        .replace("\r", "\n")
    )
    text = ZERO_WIDTH_PATTERN.sub("", text)
    text = BULLET_PATTERN.sub("- ", text)
    # Loại bỏ ký tự điều khiển không in được trừ newline và tab
    text = "".join(ch for ch in text if ch == "\n" or ch == "\t" or ch >= " ")
    # Thu gọn khoảng trắng ngang dư thừa nhưng giữ cấu trúc dòng
    text = re.sub(r"[ \t]+", " ", text)
    text = re.sub(r" *\n *", "\n", text)
    text = re.sub(r"\n{3,}", "\n\n", text)
    return text.strip()


def _infer_section_title(cleaned_text: str) -> Optional[str]:
    if not cleaned_text:
        return None
    for line in cleaned_text.splitlines():
        candidate = line.strip(" -:\t")
        if 2 <= len(candidate) <= 120 and not candidate.isdigit():
            return candidate
    return None


def _page_has_substantial_image(page: fitz.Page) -> bool:
    """Kiểm tra trang PDF có chứa ảnh nội dung đáng kể (>= 12% diện tích trang) không."""
    page_area = max(float(page.rect.get_area()), 1.0)
    try:
        for info in page.get_image_info():
            bbox = info.get("bbox")
            if not bbox or len(bbox) != 4:
                continue
            w = max(float(bbox[2]) - float(bbox[0]), 0.0)
            h = max(float(bbox[3]) - float(bbox[1]), 0.0)
            if (w * h) / page_area >= 0.12:
                return True
    except Exception:
        return bool(page.get_images())
    return False


def _try_ocr_pdf_page(page: fitz.Page, allow_vision_fallback: bool = True) -> Tuple[str, bool]:
    """
    Thực hiện OCR dự phòng cho trang PDF dạng ảnh scan/chữ ít.
    1. Ưu tiên Tesseract cục bộ nếu đã cài trên máy.
    2. Dự phòng bằng Gemini Vision OCR nếu có GEMINI_API_KEY và trang có ảnh nội dung đáng kể.
    Trả về (văn_bản_OCR, đã_gọi_vision_hay_không).
    """
    if not _page_has_substantial_image(page):
        return "", False

    if shutil.which("tesseract") is not None:
        try:
            import pytesseract
            from PIL import Image

            pix = page.get_pixmap(dpi=200)
            img = Image.open(io.BytesIO(pix.tobytes("png")))
            ocr_text = pytesseract.image_to_string(img, lang="vie+eng")
            cleaned = clean_vietnamese_text(ocr_text)
            if cleaned:
                return cleaned, False
        except Exception as exc:
            logger.warning("Tesseract OCR fallback failed on page %s: %s", page.number + 1, exc)

    if allow_vision_fallback and (settings.GEMINI_API_KEY or "").strip():
        try:
            pix = page.get_pixmap(dpi=180)
            png_bytes = pix.tobytes("png")
            response = generate_content_with_retry(
                contents=[
                    types.Part.from_bytes(data=png_bytes, mime_type="image/png"),
                    (
                        "Hãy thực hiện OCR trích xuất NGUYÊN VĂN toàn bộ chữ, tiêu đề, công thức, "
                        "bảng biểu hoặc mã nguồn xuất hiện trong hình ảnh trang tài liệu học tập này. "
                        "Giữ đúng dấu tiếng Việt. Không tóm tắt, không bình luận thêm. "
                        "Nếu hình chỉ là ảnh trang trí/logo không có chữ nội dung bài học, chỉ trả về đúng: [NO_TEXT]"
                    ),
                ],
                config=types.GenerateContentConfig(temperature=0.0),
            )
            raw_ocr = (response.text or "").strip()
            if "[NO_TEXT]" in raw_ocr:
                return "", True
            cleaned = clean_vietnamese_text(raw_ocr)
            return cleaned, True
        except Exception as exc:
            logger.warning("Gemini Vision OCR fallback failed on page %s: %s", page.number + 1, exc)
            return "", True

    return "", False


def _extract_pptx_shape_texts(shapes: Iterable) -> List[str]:
    texts: List[str] = []
    for shape in shapes:
        if hasattr(shape, "shapes"):
            texts.extend(_extract_pptx_shape_texts(shape.shapes))
        if getattr(shape, "has_text_frame", False) and shape.text_frame:
            tf_text = clean_vietnamese_text(shape.text_frame.text)
            if tf_text:
                texts.append(tf_text)
        elif hasattr(shape, "text") and shape.text:
            s_text = clean_vietnamese_text(shape.text)
            if s_text:
                texts.append(s_text)
        if getattr(shape, "has_table", False):
            for row in shape.table.rows:
                row_cells = [clean_vietnamese_text(c.text) for c in row.cells if c.text]
                if row_cells:
                    texts.append(" | ".join(row_cells))
    return texts


def extract_pages_from_file(file_path: Path, file_type: str) -> Tuple[List[ExtractedPage], int]:
    """
    Trích xuất nội dung theo từng trang/slide từ PDF, DOCX, PPTX, TXT.
    Trả về (danh_sách_trang_có_chữ, tổng_số_trang).
    """
    ftype = file_type.upper().strip()
    if ftype not in SUPPORTED_TYPES:
        raise ValueError(f"Định dạng tệp '{file_type}' không được hỗ trợ.")

    pages: List[ExtractedPage] = []

    if ftype == "PDF":
        with fitz.open(str(file_path)) as pdf_doc:
            total_pages = len(pdf_doc)
            vision_ocr_used = 0
            max_vision_ocr_pages = 10

            for idx in range(total_pages):
                page = pdf_doc[idx]
                raw = page.get_text("text") or ""
                cleaned = clean_vietnamese_text(raw)

                if len(cleaned) < 35:
                    ocr_text, used_vision = _try_ocr_pdf_page(
                        page,
                        allow_vision_fallback=(vision_ocr_used < max_vision_ocr_pages),
                    )
                    if used_vision:
                        vision_ocr_used += 1
                    if ocr_text:
                        if cleaned and ocr_text.lower() not in cleaned.lower():
                            cleaned = clean_vietnamese_text(f"{cleaned}\n{ocr_text}")
                        elif len(ocr_text) > len(cleaned):
                            cleaned = ocr_text

                if cleaned:
                    pages.append(
                        ExtractedPage(
                            page_number=idx + 1,
                            text=cleaned,
                            section_title=_infer_section_title(cleaned),
                        )
                    )
        return pages, total_pages

    if ftype == "PPTX":
        prs = Presentation(str(file_path))
        total_slides = len(prs.slides)
        for idx, slide in enumerate(prs.slides):
            title_text: Optional[str] = None
            if slide.shapes.title and slide.shapes.title.text:
                title_text = clean_vietnamese_text(slide.shapes.title.text)

            texts = _extract_pptx_shape_texts(slide.shapes)

            # Đọc thêm ghi chú thuyết trình (Speaker Notes) nếu có
            if getattr(slide, "has_notes_slide", False) and slide.notes_slide:
                notes_tf = slide.notes_slide.notes_text_frame
                if notes_tf and notes_tf.text:
                    notes_cleaned = clean_vietnamese_text(notes_tf.text)
                    if notes_cleaned:
                        texts.append(f"Ghi chú slide: {notes_cleaned}")

            # Loại bỏ các dòng trùng hệt liên tiếp (vd: title lặp lại)
            deduped: List[str] = []
            seen = set()
            for item in texts:
                key = item.lower()
                if key not in seen:
                    seen.add(key)
                    deduped.append(item)

            cleaned = clean_vietnamese_text("\n".join(deduped))
            if cleaned:
                pages.append(
                    ExtractedPage(
                        page_number=idx + 1,
                        text=cleaned,
                        section_title=title_text or _infer_section_title(cleaned),
                    )
                )
        return pages, total_slides

    if ftype == "DOCX":
        doc = DocxDocument(str(file_path))
        blocks: List[Tuple[Optional[str], str]] = []
        current_heading: Optional[str] = None
        buffer: List[str] = []
        char_budget = 0

        # Duyệt tuần tự đúng thứ tự xuất hiện của đoạn văn (w:p) và bảng biểu (w:tbl)
        for child in doc.element.body.iterchildren():
            if isinstance(child, CT_P):
                para = Paragraph(child, doc)
                txt = clean_vietnamese_text(para.text)
                if not txt:
                    continue
                style_name = (para.style.name or "").lower() if para.style else ""
                is_heading = (
                    "heading" in style_name
                    or "title" in style_name
                    or bool(re.match(r"^(chương|phần|bài|mục)\s+\w+", txt, re.I))
                )
                if is_heading:
                    if buffer:
                        blocks.append((current_heading, "\n".join(buffer)))
                        buffer = []
                        char_budget = 0
                    current_heading = txt[:200]
                buffer.append(txt)
                char_budget += len(txt)
                if char_budget >= 2200:
                    blocks.append((current_heading, "\n".join(buffer)))
                    buffer = []
                    char_budget = 0

            elif isinstance(child, CT_Tbl):
                table = Table(child, doc)
                table_lines = []
                for row in table.rows:
                    cells = [clean_vietnamese_text(cell.text) for cell in row.cells if cell.text]
                    if cells:
                        table_lines.append(" | ".join(cells))
                if table_lines:
                    tbl_text = "\n".join(table_lines)
                    buffer.append(tbl_text)
                    char_budget += len(tbl_text)
                    if char_budget >= 2200:
                        blocks.append((current_heading, "\n".join(buffer)))
                        buffer = []
                        char_budget = 0

        if buffer:
            blocks.append((current_heading, "\n".join(buffer)))

        for idx, (heading, content) in enumerate(blocks):
            pages.append(
                ExtractedPage(
                    page_number=idx + 1,
                    text=content,
                    section_title=heading or _infer_section_title(content),
                )
            )
        return pages, len(pages)

    # TXT
    try:
        raw_txt = file_path.read_text(encoding="utf-8")
    except UnicodeDecodeError:
        best = from_path(str(file_path)).best()
        raw_txt = str(best) if best is not None else file_path.read_text(errors="ignore")

    cleaned_all = clean_vietnamese_text(raw_txt)
    if not cleaned_all:
        return [], 0

    paragraphs = cleaned_all.split("\n\n")
    current_page_lines: List[str] = []
    current_len = 0
    page_no = 1
    current_heading: Optional[str] = None
    for p in paragraphs:
        first_line = p.splitlines()[0].strip()
        if re.match(r"^(chương|phần|bài|mục)\s+\w+", first_line, re.I):
            if current_page_lines:
                page_txt = "\n\n".join(current_page_lines)
                pages.append(
                    ExtractedPage(
                        page_number=page_no,
                        text=page_txt,
                        section_title=current_heading or _infer_section_title(page_txt),
                    )
                )
                page_no += 1
                current_page_lines = []
                current_len = 0
            current_heading = first_line[:200]

        if current_len + len(p) > 2500 and current_page_lines:
            page_txt = "\n\n".join(current_page_lines)
            pages.append(
                ExtractedPage(
                    page_number=page_no,
                    text=page_txt,
                    section_title=current_heading or _infer_section_title(page_txt),
                )
            )
            page_no += 1
            current_page_lines = [p]
            current_len = len(p)
        else:
            current_page_lines.append(p)
            current_len += len(p)

    if current_page_lines:
        page_txt = "\n\n".join(current_page_lines)
        pages.append(
            ExtractedPage(
                page_number=page_no,
                text=page_txt,
                section_title=current_heading or _infer_section_title(page_txt),
            )
        )

    return pages, len(pages)


def chunk_extracted_pages(
    pages: List[ExtractedPage],
    chunk_size: Optional[int] = None,
    chunk_overlap: Optional[int] = None,
) -> List[TextChunkData]:
    """
    Chia văn bản thành các Chunk có overlap giữ ngữ cảnh câu/đoạn tiếng Việt và số trang.
    """
    max_chars = chunk_size or settings.CHUNK_SIZE_CHARS
    overlap = min(chunk_overlap or settings.CHUNK_OVERLAP_CHARS, max_chars // 2)

    chunks: List[TextChunkData] = []
    chunk_idx = 0

    for page in pages:
        text = page.text.strip()
        if not text:
            continue

        section = page.section_title or _infer_section_title(text)

        if len(text) <= max_chars:
            chunks.append(
                TextChunkData(
                    chunk_index=chunk_idx,
                    page_number=page.page_number,
                    content=text,
                    section_title=section,
                )
            )
            chunk_idx += 1
            continue

        start = 0
        text_len = len(text)
        while start < text_len:
            end = min(start + max_chars, text_len)
            if end < text_len:
                window = text[start:end]
                cut_pos = max(
                    window.rfind("\n\n"),
                    window.rfind("\n"),
                    window.rfind(". "),
                    window.rfind("? "),
                    window.rfind("! "),
                    window.rfind("; "),
                )
                if cut_pos > max_chars // 2:
                    end = start + cut_pos + 1

            piece = text[start:end].strip()
            if piece:
                chunks.append(
                    TextChunkData(
                        chunk_index=chunk_idx,
                        page_number=page.page_number,
                        content=piece,
                        section_title=section,
                    )
                )
                chunk_idx += 1

            if end >= text_len:
                break
            start = max(end - overlap, start + 1)

    return chunks
