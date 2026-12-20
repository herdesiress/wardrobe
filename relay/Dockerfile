FROM python:3.13-alpine
WORKDIR /app
COPY shared_looks.py .
USER nobody
ENV ISLAND_LOOKS_BIND=0.0.0.0
EXPOSE 8765
CMD ["python", "shared_looks.py"]
