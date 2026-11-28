# Aikichun Progress App — Backend

Backend REST API for Aikichun MMA martial arts management, syllabus roadmap, and trainee progression.

## Quick Start

### 1. Run Locally (Native Windows PostgreSQL)
Prerequisite: Local PostgreSQL running on port `5432` with database `aikichun_db`.

```powershell
# Set Java 21 and launch backend (defaults to 'dev' profile)
$env:JAVA_HOME = "C:\Users\DELL\.jdks\ms-21.0.10"
.\mvnw.cmd spring-boot:run
```
*Loads `application.properties` (shared) and `application-dev.properties` (local PostgreSQL at `localhost:5432/aikichun_db`).*

### 2. Run with Docker Compose
```bash
# Start containerized PostgreSQL (port 5402) and backend
docker compose up -d
```

### 3. Run Tests
```powershell
$env:JAVA_HOME = "C:\Users\DELL\.jdks\ms-21.0.10"
.\mvnw.cmd test
```

### 4. Production Deployment (Railway)
The production profile (`prod`) is configured in `application-prod.properties` and connects to Railway PostgreSQL using environment variables without hardcoded credentials.
- See detailed guide: [`docs/deployment-railway.md`](docs/deployment-railway.md)
- Environment variable template: [`.env.example`](.env.example)

---

## Seeded Accounts & Curriculum

The application seeds default users and an initial curriculum automatically on startup (`DataInitializer`):

| Role | Email | Password | Account Status | Subscription |
|---|---|---|---|---|
| `ADMIN` | `admin@aikichun.com` | `Admin@123` | `ACTIVE` | Active (1 Year) |
| `MODERATOR` | `moderator@aikichun.com` | `Moderator@123` | `ACTIVE` | Active (1 Year) |
| `MEMBER` (Trainee) | `trainee@aikichun.com` | `Trainee@123` | `ACTIVE` | Active (1 Year) |

- **Default Roadmap**: Aikido Foundation Curriculum (Level 1 — 6th Kyu White Belt, Core Fundamentals stage, and sample technique tasks).

---

## API Documentation & Key Endpoints

- **Swagger UI**: [http://localhost:8080/swagger-ui/index.html](http://localhost:8080/swagger-ui/index.html)
- **OpenAPI JSON**: [http://localhost:8080/v3/api-docs](http://localhost:8080/v3/api-docs)

### Endpoint Overview

| Path | Allowed Roles | Description |
|---|---|---|
| `/api/v1/auth/**` | Public | Register, OTP send/verify, Login, Logout |
| `/api/v1/trainee/{traineeId}/roadmap` | `MEMBER`, `ADMIN` | Trainee syllabus hierarchy & calculated progress |
| `/api/v1/trainee/{traineeId}/tasks/**` | `MEMBER`, `ADMIN` | Update competency & checklist progress (requires active subscription) |
| `/api/v1/coach/**` | `ADMIN` | Curriculum management (roadmaps, levels, stages, tasks) |
| `/api/v1/admin/users/**` | `ADMIN`, `MODERATOR` | User management & administration |
| `/api/v1/user/**` | Authenticated | Profile & password updates |

---

## Security & Business Rules

- **Roles**: `ADMIN`, `MODERATOR`, `MEMBER`.
- **Account Statuses**: `PENDING_VERIFICATION`, `ACTIVE`, `INACTIVE`, `BLOCKED`.
- **BLOCKED Token Revocation**: Accounts changed to `BLOCKED` have previously issued JWTs neutralized immediately at the filter layer (HTTP 401).
- **IDOR Protection**: Trainees can only view or modify their own progress (`traineeId` checked against JWT subject; Admin override).
- **Subscription Validation**: Mutating task progress requires both `subscriptionStartDate` and `subscriptionEndDate` to be valid for the current date (HTTP 422 if expired/inactive).

---

## Database Migrations (Flyway)

Migrations located in `src/main/resources/db/migration/`:
- `V1__create_users_table.sql` - Users table
- `V2__update_branch_constraint.sql` - Branch constraints
- `V3__add_otp_tables.sql` - OTP tables
- `V4__add_otp_type_column.sql` - OTP type support
- `V5__domain_and_subscription_schema.sql` - Domain schema (roadmaps, levels, stages, tasks, check definitions, progress tracking) and user subscription date columns.
