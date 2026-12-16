FROM postgres:16@sha256:dd87c419ad69e8562b03fd781b009f1c3c8bc23e01aa3b95621b7397385691f8

RUN apt-get update \
    && apt-get install -y --no-install-recommends \
        postgresql-16-postgis-3 \
        postgresql-16-postgis-3-scripts \
        postgresql-16-pgvector \
    && rm -rf /var/lib/apt/lists/*

