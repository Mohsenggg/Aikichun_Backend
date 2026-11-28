# Railway Deployment Guide — Aikichun Backend

This document details the configuration and deployment procedures for running the **Aikichun Backend** Spring Boot application on [Railway](https://railway.app) connected to a Railway PostgreSQL database service.

---

## 1. Architecture Overview

- **Service Type**: Java 21 Spring Boot Web Application
- **Active Profile**: `prod` (`application-prod.properties`)
- **Database**: Managed Railway PostgreSQL Plugin / Service
- **Buildpack**: Railway Nixpacks (auto-detects Maven + OpenJDK 21) or Dockerfile
- **Schema Management**: Flyway database migrations (`classpath:db/migration`) with Hibernate schema validation (`validate` mode, avoiding automatic DDL changes in production).

---

## 2. Railway Environment Variables Reference

Configure these variables in your Railway Backend Service settings under **Variables**:

### Core Application Configuration

| Variable | Required | Default / Expected Value | Purpose |
|---|---|---|---|
| `SPRING_PROFILES_ACTIVE` | **YES** | `prod` | Tells Spring Boot to activate the production profile (`application-prod.properties`). |
| `PORT` | **YES** (auto) | Managed by Railway (e.g. `8080`) | Spring Boot binds to `server.port=${PORT:8080}` automatically. |
| `AIKICHUN_JWT_SECRET` | **YES** | Secure 256-bit Hex/Base64 string (min 64 chars hex) | Secret key used for signing and verifying JWT tokens. **Must never be committed to git**. |
| `AIKICHUN_JWT_EXPIRATION_HOURS` | NO | `12` | JWT token validity duration in hours. |

---

### Database Configuration (Railway PostgreSQL)

You have two recommended options to wire your PostgreSQL database in Railway:

#### Option A: Direct JDBC URL (Recommended)
Add a single environment variable referencing Railway PostgreSQL's `DATABASE_URL`:

| Variable | Required | Value / Railway Reference | Purpose |
|---|---|---|---|
| `SPRING_DATASOURCE_URL` | **YES** | `jdbc:${{Postgres.DATABASE_URL}}` | Connects Spring Boot to PostgreSQL. Note the required `jdbc:` prefix prepended to Railway's `DATABASE_URL`. |

> [!IMPORTANT]
> Railway's standard `DATABASE_URL` starts with `postgresql://`. Standard JDBC drivers require the `jdbc:` prefix (i.e. `jdbc:postgresql://...`). Prepending `jdbc:` as `jdbc:${{Postgres.DATABASE_URL}}` provides a seamless connection without needing separate credentials.

#### Option B: Component Variable References
Alternatively, configure individual PostgreSQL properties referencing the Railway Postgres service:

| Variable | Required | Value / Railway Reference | Purpose |
|---|---|---|---|
| `PGHOST` | YES | `${{Postgres.PGHOST}}` | PostgreSQL internal host (e.g. `postgres.railway.internal`). |
| `PGPORT` | YES | `${{Postgres.PGPORT}}` | PostgreSQL port (usually `5432`). |
| `PGDATABASE` | YES | `${{Postgres.PGDATABASE}}` | PostgreSQL database name (usually `railway`). |
| `PGUSER` | YES | `${{Postgres.PGUSER}}` | PostgreSQL username (usually `postgres`). |
| `PGPASSWORD` | YES | `${{Postgres.PGPASSWORD}}` | PostgreSQL user password. |

*Replace `Postgres` with the exact name of your PostgreSQL service in your Railway project if different (e.g., `PostgreSQL`).*

---

### Connection Pool & Flyway (Optional Overrides)

| Variable | Required | Default Value | Purpose |
|---|---|---|---|
| `HIKARI_MAX_POOL_SIZE` | NO | `10` | Maximum HikariCP pool size. |
| `HIKARI_MIN_IDLE` | NO | `2` | Minimum HikariCP idle connections. |
| `FLYWAY_ENABLED` | NO | `true` | Executes Flyway migrations on startup. |

---

### Mail & SMTP Configuration (For OTP Emails)

| Variable | Required | Example Value | Purpose |
|---|---|---|---|
| `SMTP_HOST` | NO | `smtp.gmail.com` | SMTP host for sending verification OTPs. |
| `SMTP_PORT` | NO | `587` | SMTP port (STARTTLS). |
| `SMTP_USERNAME` | Conditional | `noreply@yourdomain.com` | SMTP authentication username. |
| `SMTP_PASSWORD` | Conditional | `your-app-password` | SMTP app password / token. |
| `SMTP_AUTH` | NO | `true` | Enable SMTP authentication. |
| `SMTP_STARTTLS` | NO | `true` | Enable STARTTLS encryption. |
| `SMTP_FROM_EMAIL` | NO | `noreply@aikichun.com` | Sender email address in OTP emails. |
| `SMTP_FROM_NAME` | NO | `AIKICHUN MMA` | Sender display name. |
| `OTP_EXPIRY_MINUTES` | NO | `5` | OTP validity window in minutes. |

---

### CORS & Storage Configuration

| Variable | Required | Default / Example Value | Purpose |
|---|---|---|---|
| `CORS_ALLOWED_ORIGINS` | NO | `https://your-frontend.up.railway.app` | Allowed origins for cross-origin requests. |
| `UPLOAD_DIR` | NO | `./uploads` | Directory for uploaded profile/ID files. |

---

## 3. Railway Deployment Settings

In your Railway service settings under **Settings**:

### Root Directory
- If your Git repository root is `D:\Software\Aiki\aiki-project` (containing the `Aikichun` subfolder), set:
  - **Root Directory**: `Aikichun`
- If you push only the `Aikichun` repository directly:
  - **Root Directory**: `/` (default)

### Build Command
Railway's Nixpacks automatically builds Maven applications. To avoid running integration tests that require a local database during the build phase:
- **Build Command**:
  ```bash
  ./mvnw clean package -DskipTests
  ```

### Start Command
Railway automatically detects the packaged JAR. To be explicit:
- **Start Command**:
  ```bash
  java -Dserver.port=$PORT -jar target/aikichun-backend-0.0.1-SNAPSHOT.jar
  ```

---

## 4. Deployment Step-by-Step Checklist

1. **Create PostgreSQL Service in Railway**:
   - In your Railway project, click **New** -> **Database** -> **Add PostgreSQL**.
2. **Deploy Backend Service**:
   - Click **New** -> **GitHub Repo** -> select the repository.
   - Under service **Settings**, set **Root Directory** to `Aikichun` (if in monorepo).
   - Set **Build Command** to `./mvnw clean package -DskipTests`.
3. **Add Environment Variables**:
   - In the Backend service **Variables** tab, add:
     - `SPRING_PROFILES_ACTIVE` = `prod`
     - `SPRING_DATASOURCE_URL` = `jdbc:${{Postgres.DATABASE_URL}}`
     - `AIKICHUN_JWT_SECRET` = `<your-secure-random-secret>`
     - (Add SMTP, CORS, etc. as needed)
4. **Deploy & Verify Logs**:
   - Trigger a deploy.
   - Inspect build and runtime logs:
     - Verify profile activation: `The following 1 profile is active: "prod"`
     - Verify Flyway execution: `Successfully validated 5 migrations` / `DbMigrate: Current version of schema "public": 5`
     - Verify Tomcat startup: `Tomcat started on port(s): [port] (http)`

