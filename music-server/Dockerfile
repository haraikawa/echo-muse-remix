FROM python:3.12-slim
RUN apt-get update && apt-get install -y --no-install-recommends ffmpeg && rm -rf /var/lib/apt/lists/* && pip install --no-cache-dir mutagen==1.47.0
WORKDIR /srv
COPY --chmod=0444 music.py .
ENV HOME=/srv PYTHONDONTWRITEBYTECODE=1
CMD ["python","music.py"]
