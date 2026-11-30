import psycopg

from app.config import Settings


def open_readonly_connection(
    settings: Settings,
    connect_timeout: int = 5,
) -> psycopg.Connection:
    return psycopg.connect(
        settings.database_url,
        connect_timeout=connect_timeout,
        options="-c default_transaction_read_only=on",
    )
