# 3.13 rather than the newest Python, so RapidOCR and onnxruntime have wheels in milestone 10.
FROM python:3.13-slim
RUN useradd --system --uid 10001 ocr
WORKDIR /app
COPY server.py .
USER ocr
EXPOSE 8090
CMD ["python", "server.py"]
