-- Tablas de apoyo para la API REST de Actel-Web sobre el esquema onboarding_dam2.sql.
-- No modifica las tablas originales; se aplica de forma idempotente al arrancar la API.

CREATE TABLE IF NOT EXISTS actel_view_config (
    id integer PRIMARY KEY CHECK (id = 1),
    welcome_text text NOT NULL,
    theme text NOT NULL,
    show_warnings boolean NOT NULL DEFAULT true,
    updated_at timestamptz NOT NULL DEFAULT now()
);

INSERT INTO actel_view_config (id, welcome_text, theme, show_warnings)
VALUES (1, 'Un buen comienzo se construye paso a paso.', 'red', true)
ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS actel_mentor_warnings (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    employee_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    title text NOT NULL,
    message text NOT NULL,
    severity text NOT NULL DEFAULT 'info' CHECK (severity IN ('info', 'urgent')),
    created_by text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS ix_actel_mentor_warnings_employee
    ON actel_mentor_warnings (employee_id);

CREATE TABLE IF NOT EXISTS actel_task_states (
    task_id uuid PRIMARY KEY REFERENCES onboarding_tasks(id) ON DELETE CASCADE,
    frontend_status text NOT NULL
        CHECK (frontend_status IN ('not_started', 'in_progress', 'needs_review', 'verified')),
    updated_at timestamptz NOT NULL DEFAULT now()
);
