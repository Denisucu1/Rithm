"""Optional email notification sent when a new alert episode is stored."""

from __future__ import annotations

import logging
import smtplib
from email.message import EmailMessage
from typing import Any

from app.config import Settings

logger = logging.getLogger(__name__)


def send_alert_email(settings: Settings, alert_payload: dict[str, Any]) -> bool:
    """Send a plain-text family notification email if enabled via config.

    Returns True if an email was sent, False if disabled or skipped.
    """
    if not settings.email_alerts_enabled:
        return False
    if not settings.smtp_host or not settings.alert_to_email:
        logger.warning("Email alerts enabled but SMTP host or recipient is missing.")
        return False

    msg = EmailMessage()
    msg["Subject"] = f"Ritm notice: sustained change observed ({alert_payload['user_id']})"
    msg["From"] = settings.alert_from_email
    msg["To"] = settings.alert_to_email
    msg.set_content(
        "Hello,\n\n"
        f"Ritm has flagged a sustained change as of {alert_payload['as_of_date']}.\n"
        f"Summary: {alert_payload['reason']}\n\n"
        "Ritm flags changes and recommends a consultation with a doctor. "
        "It does not replace a medical assessment.\n"
    )

    try:
        with smtplib.SMTP(settings.smtp_host, settings.smtp_port, timeout=10) as server:
            server.starttls()
            if settings.smtp_user:
                server.login(settings.smtp_user, settings.smtp_password)
            server.send_message(msg)
        return True
    except Exception as exc:  # pragma: no cover - network dependent
        logger.error("Failed to send alert email: %s", exc)
        return False
