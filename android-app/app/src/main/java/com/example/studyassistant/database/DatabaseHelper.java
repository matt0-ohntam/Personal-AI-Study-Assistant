package com.example.studyassistant.database;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

/**
 * Lớp quản lý cơ sở dữ liệu SQLite cục bộ theo chuẩn Chương 6 (SQLiteOpenHelper).
 * Áp dụng mẫu Singleton để tránh tạo nhiều kết nối hoặc tạo mới database trùng lặp.
 */
public class DatabaseHelper extends SQLiteOpenHelper {

    public static final String DATABASE_NAME = "study_assistant.db";
    public static final int DATABASE_VERSION = 1;

    // Tên các bảng
    public static final String TABLE_SUBJECTS = "subjects";
    public static final String TABLE_DOCUMENTS = "documents";
    public static final String TABLE_CONVERSATIONS = "conversations";
    public static final String TABLE_MESSAGES = "messages";
    public static final String TABLE_SUMMARIES = "summaries";
    public static final String TABLE_EXAMS = "exams";
    public static final String TABLE_EXAM_QUESTIONS = "exam_questions";
    public static final String TABLE_FLASHCARDS = "flashcards";
    public static final String TABLE_STUDY_PROGRESS = "study_progress";

    private static volatile DatabaseHelper instance;

    public static synchronized DatabaseHelper getInstance(Context context) {
        if (instance == null) {
            instance = new DatabaseHelper(context.getApplicationContext());
        }
        return instance;
    }

    private DatabaseHelper(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        super.onConfigure(db);
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override
    public void onOpen(SQLiteDatabase db) {
        super.onOpen(db);
        if (!db.isReadOnly()) {
            db.execSQL("PRAGMA foreign_keys = ON;");
        }
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.beginTransaction();
        try {
            createAllTables(db);
            createIndexes(db);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /**
     * Nâng cấp schema theo từng phiên bản tăng dần (incremental migration)
     * để bảo toàn tuyệt đối dữ liệu hiện có của người dùng.
     */
    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        db.beginTransaction();
        try {
            // Dự phòng cho các bản nâng cấp schema tương lai mà không xóa bảng cũ:
            // if (oldVersion < 2) {
            //     db.execSQL("ALTER TABLE ...");
            // }
            createAllTables(db);
            createIndexes(db);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private void createAllTables(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_SUBJECTS + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "remote_id TEXT, "
                + "user_id TEXT NOT NULL, "
                + "name TEXT NOT NULL, "
                + "description TEXT, "
                + "created_at TEXT NOT NULL, "
                + "updated_at TEXT NOT NULL"
                + ");");

        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_DOCUMENTS + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "remote_id TEXT, "
                + "user_id TEXT NOT NULL, "
                + "subject_id INTEGER NOT NULL, "
                + "file_name TEXT NOT NULL, "
                + "file_type TEXT NOT NULL, "
                + "file_size INTEGER NOT NULL, "
                + "file_hash TEXT, "
                + "local_uri TEXT, "
                + "local_path TEXT, "
                + "total_pages INTEGER DEFAULT 0, "
                + "processing_status TEXT NOT NULL, "
                + "uploaded_at TEXT NOT NULL, "
                + "error_message TEXT, "
                + "FOREIGN KEY(subject_id) REFERENCES " + TABLE_SUBJECTS + "(id) ON DELETE CASCADE"
                + ");");

        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_CONVERSATIONS + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "remote_id TEXT, "
                + "user_id TEXT NOT NULL, "
                + "subject_id INTEGER, "
                + "document_ids_json TEXT, "
                + "title TEXT NOT NULL, "
                + "created_at TEXT NOT NULL, "
                + "updated_at TEXT NOT NULL, "
                + "FOREIGN KEY(subject_id) REFERENCES " + TABLE_SUBJECTS + "(id) ON DELETE CASCADE"
                + ");");

        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_MESSAGES + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "remote_id TEXT, "
                + "conversation_id INTEGER NOT NULL, "
                + "sender TEXT NOT NULL, "
                + "content TEXT NOT NULL, "
                + "sources_json TEXT, "
                + "created_at TEXT NOT NULL, "
                + "FOREIGN KEY(conversation_id) REFERENCES " + TABLE_CONVERSATIONS + "(id) ON DELETE CASCADE"
                + ");");

        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_SUMMARIES + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "remote_id TEXT, "
                + "user_id TEXT NOT NULL, "
                + "subject_id INTEGER, "
                + "document_id INTEGER, "
                + "summary_type TEXT NOT NULL, "
                + "scope_info TEXT, "
                + "title TEXT NOT NULL, "
                + "content TEXT NOT NULL, "
                + "sources_json TEXT, "
                + "created_at TEXT NOT NULL, "
                + "FOREIGN KEY(subject_id) REFERENCES " + TABLE_SUBJECTS + "(id) ON DELETE CASCADE, "
                + "FOREIGN KEY(document_id) REFERENCES " + TABLE_DOCUMENTS + "(id) ON DELETE CASCADE"
                + ");");

        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_EXAMS + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "remote_id TEXT, "
                + "user_id TEXT NOT NULL, "
                + "subject_id INTEGER, "
                + "title TEXT NOT NULL, "
                + "exam_config_json TEXT, "
                + "total_questions INTEGER DEFAULT 0, "
                + "correct_count INTEGER DEFAULT 0, "
                + "score REAL, "
                + "duration INTEGER DEFAULT 0, "
                + "status TEXT DEFAULT 'CREATED', "
                + "created_at TEXT NOT NULL, "
                + "submitted_at TEXT, "
                + "FOREIGN KEY(subject_id) REFERENCES " + TABLE_SUBJECTS + "(id) ON DELETE CASCADE"
                + ");");

        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_EXAM_QUESTIONS + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "remote_id TEXT, "
                + "exam_id INTEGER NOT NULL, "
                + "question_text TEXT NOT NULL, "
                + "question_type TEXT NOT NULL, "
                + "options_json TEXT, "
                + "correct_answer TEXT, "
                + "user_answer TEXT, "
                + "is_correct INTEGER DEFAULT 0, "
                + "ai_feedback TEXT, "
                + "explanation TEXT, "
                + "difficulty TEXT, "
                + "source_document TEXT, "
                + "source_page INTEGER DEFAULT 0, "
                + "FOREIGN KEY(exam_id) REFERENCES " + TABLE_EXAMS + "(id) ON DELETE CASCADE"
                + ");");

        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_FLASHCARDS + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "remote_id TEXT, "
                + "user_id TEXT NOT NULL, "
                + "subject_id INTEGER, "
                + "document_id INTEGER, "
                + "front_content TEXT NOT NULL, "
                + "back_content TEXT NOT NULL, "
                + "difficulty TEXT DEFAULT 'MEDIUM', "
                + "review_status TEXT DEFAULT 'NEW', "
                + "next_review_date TEXT, "
                + "created_at TEXT NOT NULL, "
                + "updated_at TEXT, "
                + "FOREIGN KEY(subject_id) REFERENCES " + TABLE_SUBJECTS + "(id) ON DELETE CASCADE, "
                + "FOREIGN KEY(document_id) REFERENCES " + TABLE_DOCUMENTS + "(id) ON DELETE SET NULL"
                + ");");

        db.execSQL("CREATE TABLE IF NOT EXISTS " + TABLE_STUDY_PROGRESS + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                + "user_id TEXT NOT NULL, "
                + "subject_id INTEGER NOT NULL, "
                + "total_questions INTEGER DEFAULT 0, "
                + "correct_answers INTEGER DEFAULT 0, "
                + "total_study_time INTEGER DEFAULT 0, "
                + "updated_at TEXT NOT NULL, "
                + "UNIQUE(user_id, subject_id), "
                + "FOREIGN KEY(subject_id) REFERENCES " + TABLE_SUBJECTS + "(id) ON DELETE CASCADE"
                + ");");
    }

    private void createIndexes(SQLiteDatabase db) {
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_subjects_user ON "
                + TABLE_SUBJECTS + "(user_id);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_documents_user_subject ON "
                + TABLE_DOCUMENTS + "(user_id, subject_id);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_documents_status ON "
                + TABLE_DOCUMENTS + "(processing_status);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_conversations_user_subject ON "
                + TABLE_CONVERSATIONS + "(user_id, subject_id);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_messages_conversation ON "
                + TABLE_MESSAGES + "(conversation_id);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_summaries_user_doc ON "
                + TABLE_SUMMARIES + "(user_id, document_id);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_exams_user_subject ON "
                + TABLE_EXAMS + "(user_id, subject_id);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_exam_questions_exam ON "
                + TABLE_EXAM_QUESTIONS + "(exam_id);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_flashcards_user_subject ON "
                + TABLE_FLASHCARDS + "(user_id, subject_id);");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_flashcards_next_review ON "
                + TABLE_FLASHCARDS + "(user_id, next_review_date);");
    }
}

