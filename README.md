# API ActelGrup Onboarding

Servicio Spring Boot (Java 25, Spring Boot 4.2, JDBC + PostgreSQL) que sirve el contrato REST consumido por `Web-Actel/Actel-Web/frontend`.

## Conexión a PostgreSQL

Configuración por defecto en `src/main/resources/application.properties`:

| Propiedad | Valor por defecto | Variable de entorno |
| --- | --- | --- |
| `spring.datasource.url` | `jdbc:postgresql://10.2.150.206:5432/postgres` | `ACTEL_DB_URL` |
| `spring.datasource.username` | `postgres` | `ACTEL_DB_USER` |
| `spring.datasource.password` | `1234` | `ACTEL_DB_PASSWORD` |
| `actel.token.secret` | secreto de desarrollo | `ACTEL_TOKEN_SECRET` |
| `actel.token.ttl-seconds` | `28800` (8 h) | `ACTEL_TOKEN_TTL_SECONDS` |
| `actel.cors.allowed-origins` | `http://localhost:*,http://127.0.0.1:*` | `ACTEL_CORS_ORIGINS` |

Se usa JDBC puro (`spring-boot-starter-jdbc` + `org.postgresql:postgresql`), sin JPA y sin `spring.sql.init` sobre el esquema existente. `NO TOCAR/bbdd_innova_app/onboarding_dam2.sql` no se modifica.

Al arrancar, `DatabaseInitializer` aplica `src/main/resources/actel-schema.sql` (idempotente) para crear las tablas de apoyo de la API:

- `actel_view_config`: texto de bienvenida, tema y visibilidad de avisos.
- `actel_mentor_warnings`: avisos creados por mentores.
- `actel_task_states`: correspondencia entre estados del frontend y actividades (`onboarding_tasks`), complementando `completed_at`, `verified_at` y `task_events`.

## Arranque y pruebas

```powershell
cd API
.\mvnw.cmd test
.\mvnw.cmd spring-boot:run
```

También se puede empaquetar y ejecutar el JAR:

```powershell
.\mvnw.cmd clean package
java -jar target\API-0.0.1-SNAPSHOT.jar
```

La API escucha en `http://localhost:8080/api`.

## Autenticación y roles

`POST /api/auth/login` recibe `{ "dni": "...", "password": "..." }`, comprueba `users.national_id` y `users.password_hash` (bcrypt con `spring-security-crypto`) y devuelve `{ role, employeeId, token, mentorId }`. El token es un valor firmado con HMAC-SHA256 (`<payloadBase64Url>.<firmaBase64Url>`) con `sub`, `role`, `mentorId`, `iat` y `exp`; se verifica en cada petición protegida.

Mapeo de `users.app_role`:

| `app_role` | `role` devuelto | Alcance |
| --- | --- | --- |
| `admin_hr` | `admin` | Todos los empleados, tareas y avisos; cambia estados de tareas y configuración visual. |
| `manager` | `mentor` | `mentorId = users.id`; filtra `onboardings.manager_id`; crea y elimina avisos solo de su equipo. |
| `employee` | `employee` | Solo su propia ficha, tareas y avisos. |

Credenciales de prueba presentes en la base de datos (contraseña `Test1234!`):

- Admin: `12345678Z` (Marta Soler Pons).
- Mentores: `23456789D` (Laura Martí Gil) y `34567890V` (Jordi Puig Ferrer).
- Empleados: `45678901G`, `56789012B`, `67890123B`, `78901234X`, `X1234567L`, `Y7654321G`.

## Endpoints

Todas las rutas excepto `/api/info` y `/api/auth/login` requieren `Authorization: Bearer <token>`. Un token ausente o inválido responde `401`; una operación fuera del rol o del equipo asignado responde `403`. La cabecera `X-Actel-Role` no se usa en la API real.

| Método | Ruta | Descripción |
| --- | --- | --- |
| `GET` | `/api/info` | Estado del servidor. |
| `POST` | `/api/auth/login` | Autenticación contra `users`. |
| `GET` | `/api/employees` | Empleados accesibles; admite `?mentorId=` (admin) y devuelve `mentorId` (`onboardings.manager_id`). |
| `GET` | `/api/tasks` | Actividades accesibles; admite `?employeeId=`. |
| `GET` | `/api/statuses` | Estados del frontend (`not_started`, `in_progress`, `needs_review`, `verified`). |
| `GET` | `/api/warnings` | Avisos sin resolver (`warning_log` + `actel_mentor_warnings`); admite `?employeeId=`. |
| `PATCH` | `/api/tasks/{id}/status` | Solo `admin`; actualiza `onboarding_tasks`, `actel_task_states` y `task_events`. |
| `POST` | `/api/warnings` | Solo `mentor`; valida que `employeeId` pertenezca a su equipo. |
| `DELETE` | `/api/warnings/{id}` | Solo `mentor`; elimina aviso manual o marca como resuelto un `warning_log` de su equipo. |
| `GET` | `/api/view-config` | Configuración visual. |
| `PATCH` | `/api/view-config` | Solo `admin`; guarda `welcomeText`, `theme` (`red`/`green`/`teal`) y `showWarnings`. |

Los estados de `onboarding_tasks.status` (`pending`, `in_review`, `done`) se traducen a `not_started`, `needs_review` y `verified` salvo que exista una override explícita en `actel_task_states`.
