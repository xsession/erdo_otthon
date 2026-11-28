FROM python:3.12-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    DATA_DIR=/data \
    PORT=8080

WORKDIR /app
COPY web/ /app/web/

RUN addgroup --system --gid 10001 erdo \
    && adduser --system --uid 10001 --ingroup erdo --home /nonexistent erdo \
    && mkdir -p /data \
    && chown -R erdo:erdo /data

USER 10001:10001
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=3s --start-period=10s --retries=3 \
  CMD python -c "from urllib.request import urlopen; urlopen('http://127.0.0.1:8080/health', timeout=2).read()"

CMD ["python", "/app/web/server.py"]
