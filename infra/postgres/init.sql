-- Enable spatial (PostGIS) and vector similarity (pgvector) extensions on initial DB creation.
CREATE EXTENSION IF NOT EXISTS postgis;
CREATE EXTENSION IF NOT EXISTS vector;
