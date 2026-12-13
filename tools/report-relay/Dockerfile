FROM python:3.12-slim
RUN useradd --system --uid 10001 --home /app relay && mkdir -p /app /data && chown relay /data
WORKDIR /app
COPY relay.py /app/relay.py
USER relay
ENV PORT=8787 DATA_DIR=/data PYTHONUNBUFFERED=1
EXPOSE 8787
VOLUME /data
CMD ["python3", "/app/relay.py"]
