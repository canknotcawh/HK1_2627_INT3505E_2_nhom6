FROM python:3.12-slim
ENV PYTHONUNBUFFERED=1 HF_HOME=/models/huggingface PADDLE_PDX_CACHE_HOME=/models/paddlex
RUN apt-get update && apt-get install -y --no-install-recommends libgl1 libglib2.0-0 libgomp1 && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir torch==2.7.1 torchvision==0.22.1 --index-url https://download.pytorch.org/whl/cpu && pip install --no-cache-dir -r requirements.txt
COPY *.py ./
CMD ["gunicorn", "--bind", "0.0.0.0:8092", "--workers", "1", "--threads", "4", "app:app"]
