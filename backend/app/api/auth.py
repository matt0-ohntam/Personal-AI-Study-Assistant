from datetime import datetime, timezone
from fastapi import APIRouter, Depends, HTTPException, status
import jwt
from sqlalchemy import func
from sqlalchemy.orm import Session

from app.api.deps import get_current_user
from app.core.security import (
    create_access_token,
    create_refresh_token,
    decode_jwt_token,
    hash_password,
    verify_password,
)
from app.database.session import get_db
from app.models.entities import RefreshToken, User
from app.schemas.api_schemas import (
    AuthTokenResponse,
    ChangePasswordRequest,
    LoginRequest,
    LogoutRequest,
    RefreshTokenRequest,
    RegisterRequest,
    UpdateProfileRequest,
    UserResponse,
)

router = APIRouter(prefix="/api/auth", tags=["Authentication"])


def _issue_token_pair(db: Session, user: User) -> AuthTokenResponse:
    access_token = create_access_token(user_id=user.id, email=user.email)
    refresh_token, jti, expires_at = create_refresh_token(user_id=user.id)

    rt_record = RefreshToken(
        user_id=user.id,
        jti=jti,
        expires_at=expires_at,
        is_revoked=False,
    )
    db.add(rt_record)
    db.commit()

    return AuthTokenResponse(
        access_token=access_token,
        refresh_token=refresh_token,
        user=UserResponse.model_validate(user),
    )


@router.post("/register", response_model=AuthTokenResponse, status_code=status.HTTP_201_CREATED)
def register_user(payload: RegisterRequest, db: Session = Depends(get_db)):
    norm_email = payload.email.strip().lower()
    existing = db.query(User).filter(func.lower(User.email) == norm_email).first()
    if existing:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="Email này đã được đăng ký tài khoản.",
        )

    new_user = User(
        full_name=payload.full_name.strip(),
        email=norm_email,
        password_hash=hash_password(payload.password),
    )
    db.add(new_user)
    db.commit()
    db.refresh(new_user)
    return _issue_token_pair(db, new_user)


@router.post("/login", response_model=AuthTokenResponse)
def login_user(payload: LoginRequest, db: Session = Depends(get_db)):
    norm_email = payload.email.strip().lower()
    user = db.query(User).filter(func.lower(User.email) == norm_email).first()
    if not user or not verify_password(payload.password, user.password_hash):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Email hoặc mật khẩu không chính xác.",
        )
    return _issue_token_pair(db, user)


@router.post("/refresh", response_model=AuthTokenResponse)
def refresh_session(payload: RefreshTokenRequest, db: Session = Depends(get_db)):
    try:
        decoded = decode_jwt_token(payload.refresh_token)
    except jwt.ExpiredSignatureError:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Refresh token đã hết hạn, vui lòng đăng nhập lại.",
        )
    except jwt.InvalidTokenError:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Refresh token không hợp lệ.",
        )

    if decoded.get("type") != "refresh":
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Token cung cấp không phải là refresh token.",
        )

    jti = decoded.get("jti", "")
    user_id = int(decoded.get("sub", 0))
    stored = (
        db.query(RefreshToken)
        .filter(
            RefreshToken.jti == jti,
            RefreshToken.user_id == user_id,
            RefreshToken.is_revoked.is_(False),
        )
        .first()
    )
    if not stored:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Phiên đăng nhập đã bị thu hồi hoặc không tồn tại.",
        )

    now = datetime.now(timezone.utc)
    exp_aware = (
        stored.expires_at.replace(tzinfo=timezone.utc)
        if stored.expires_at.tzinfo is None
        else stored.expires_at
    )
    if exp_aware < now:
        stored.is_revoked = True
        db.commit()
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Refresh token đã hết hạn.",
        )

    # Thu hồi refresh token cũ (Token Rotation)
    stored.is_revoked = True
    user = db.query(User).filter(User.id == user_id).first()
    if not user:
        db.commit()
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Người dùng không tồn tại.",
        )

    return _issue_token_pair(db, user)


@router.get("/me", response_model=UserResponse)
def get_my_profile(current_user: User = Depends(get_current_user)):
    return UserResponse.model_validate(current_user)


@router.put("/me", response_model=UserResponse)
def update_my_profile(
    payload: UpdateProfileRequest,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    current_user.full_name = payload.full_name.strip()
    db.commit()
    db.refresh(current_user)
    return UserResponse.model_validate(current_user)


@router.post("/change-password")
def change_password(
    payload: ChangePasswordRequest,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    if not verify_password(payload.current_password, current_user.password_hash):
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Mật khẩu hiện tại không chính xác.",
        )
    current_user.password_hash = hash_password(payload.new_password)
    # Thu hồi các refresh token cũ để đảm bảo an toàn phiên
    db.query(RefreshToken).filter(RefreshToken.user_id == current_user.id).update(
        {"is_revoked": True}
    )
    db.commit()
    return {"message": "Đổi mật khẩu thành công."}


@router.post("/logout")
def logout_user(
    payload: LogoutRequest,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    if payload.refresh_token:
        try:
            decoded = decode_jwt_token(payload.refresh_token)
            jti = decoded.get("jti")
            if jti:
                db.query(RefreshToken).filter(
                    RefreshToken.jti == jti,
                    RefreshToken.user_id == current_user.id,
                ).update({"is_revoked": True})
                db.commit()
        except jwt.InvalidTokenError:
            pass
    return {"message": "Đã đăng xuất thành công."}
