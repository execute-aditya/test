import logging
from typing import Any
from app.core.config import Settings

logger = logging.getLogger("waysync.notifications")


class NotificationService:
    """Dispatches FCM push notifications via firebase-admin when configured, else logs."""

    def __init__(self) -> None:
        self._initialized = False
        self._app = None

    def _ensure_firebase(self, settings: Settings) -> bool:
        if not settings.firebase_credentials_path:
            return False
        if self._initialized:
            return self._app is not None
        self._initialized = True
        try:
            import firebase_admin
            from firebase_admin import credentials

            cred = credentials.Certificate(settings.firebase_credentials_path)
            self._app = firebase_admin.initialize_app(cred)
            return True
        except Exception as exc:
            logger.warning("Firebase Admin initialization skipped: %s", exc)
            self._app = None
            return False

    async def send_push(
        self,
        tokens: list[str],
        title: str,
        body: str,
        data: dict[str, str],
        settings: Settings,
        high_priority: bool = False,
    ) -> int:
        valid_tokens = [t for t in tokens if t]
        if not valid_tokens:
            return 0
        if not self._ensure_firebase(settings):
            logger.info(
                "FCM[dry-run] priority=%s tokens=%d title=%r body=%r data=%s",
                "high" if high_priority else "normal",
                len(valid_tokens),
                title,
                body,
                data,
            )
            return len(valid_tokens)

        try:
            from firebase_admin import messaging

            android_cfg = messaging.AndroidConfig(
                priority="high" if high_priority else "normal",
            )
            message = messaging.MulticastMessage(
                tokens=valid_tokens,
                notification=messaging.Notification(title=title, body=body),
                data=data,
                android=android_cfg,
            )
            response = messaging.send_each_for_multicast(message)
            return response.success_count
        except Exception as exc:
            logger.warning("FCM send failed: %s", exc)
            return 0


notification_service = NotificationService()
