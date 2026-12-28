FROM python:3.13-slim
WORKDIR /srv
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY app app
RUN useradd --system relay && mkdir /data && chown relay /data
USER relay
ENV SR_DATABASE_URL=sqlite:////data/socialreset.db
EXPOSE 8099
# One process: the rate limits live in its memory.
CMD ["sh", "-c", "exec uvicorn app.main:app --host 0.0.0.0 --port ${PORT:-8099} --proxy-headers --forwarded-allow-ips '*'"]
