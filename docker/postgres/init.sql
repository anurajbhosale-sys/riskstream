-- One Postgres instance, one database per service (no service reads another's tables).
CREATE DATABASE txdb;
CREATE DATABASE riskdb;
CREATE DATABASE casedb;
\connect casedb
CREATE EXTENSION IF NOT EXISTS vector;
