CREATE TABLE IF NOT EXISTS users (
 id uuid PRIMARY KEY, email text NOT NULL UNIQUE, name text NOT NULL, document text NOT NULL,
 password_hash text NOT NULL, role text NOT NULL CHECK(role IN ('USER','ADMIN','READER')),
 operator_id text CHECK(operator_id IN ('A','B')), created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS sessions (
 token_hash text PRIMARY KEY, user_id uuid NOT NULL REFERENCES users(id), expires_at timestamptz NOT NULL
);
CREATE TABLE IF NOT EXISTS wallets (
 user_id uuid PRIMARY KEY REFERENCES users(id), balance integer NOT NULL DEFAULT 0 CHECK(balance>=0),
 window_start timestamptz, origin_operator text, discount_used boolean NOT NULL DEFAULT false,
 last_tap timestamptz, last_operator text
);
CREATE TABLE IF NOT EXISTS applications (
 id uuid PRIMARY KEY, user_id uuid NOT NULL REFERENCES users(id), kind text NOT NULL CHECK(kind IN ('IDENTITY','UNIVERSITARIO','PNP','CONADIS')),
 status text NOT NULL DEFAULT 'PENDING' CHECK(status IN ('PENDING','APPROVED','REJECTED','REVOKED')),
 provider text NOT NULL DEFAULT 'SIMULATED', document_ref text NOT NULL, evidence text NOT NULL,
 reviewed_by uuid REFERENCES users(id), reviewed_at timestamptz, expires_at timestamptz, reason text,
 created_at timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS one_pending_application ON applications(user_id,kind) WHERE status='PENDING';
CREATE TABLE IF NOT EXISTS credentials (
 id uuid PRIMARY KEY, user_id uuid NOT NULL REFERENCES users(id), public_key text NOT NULL,
 revoked boolean NOT NULL DEFAULT false, created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS challenges (
 id uuid PRIMARY KEY, reader_id uuid NOT NULL REFERENCES users(id), operator_id text NOT NULL,
 payload text NOT NULL, expires_at timestamptz NOT NULL, consumed boolean NOT NULL DEFAULT false
);
CREATE TABLE IF NOT EXISTS entries (
 id uuid PRIMARY KEY, user_id uuid NOT NULL REFERENCES users(id), type text NOT NULL CHECK(type IN ('TOPUP','TRIP')),
 amount integer NOT NULL CHECK(amount>=0), balance_after integer NOT NULL CHECK(balance_after>=0),
 operator_id text, profile text NOT NULL, base integer NOT NULL DEFAULT 0, profile_discount integer NOT NULL DEFAULT 0,
 transfer_discount integer NOT NULL DEFAULT 0, created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS operations (
 user_id uuid NOT NULL REFERENCES users(id), key text NOT NULL, fingerprint text NOT NULL, result jsonb NOT NULL,
 created_at timestamptz NOT NULL DEFAULT now(), PRIMARY KEY(user_id,key)
);
CREATE TABLE IF NOT EXISTS audit (
 id bigserial PRIMARY KEY, actor_id uuid REFERENCES users(id), action text NOT NULL, target_id text NOT NULL,
 detail text NOT NULL, created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS entries_user_time ON entries(user_id,created_at DESC);

-- Actualiza también las instalaciones que ya tenían solicitudes registradas.
DO $$
BEGIN
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='applications'::regclass AND conname='applications_kind_v2') THEN
   ALTER TABLE applications DROP CONSTRAINT IF EXISTS applications_kind_check;
   ALTER TABLE applications ADD CONSTRAINT applications_kind_v2 CHECK(kind IN ('IDENTITY','UNIVERSITARIO','INSTITUTO','ESCOLAR','PNP','CONADIS'));
 END IF;
END $$;
ALTER TABLE users ADD COLUMN IF NOT EXISTS verified boolean NOT NULL DEFAULT false;
CREATE TABLE IF NOT EXISTS codes(user_id uuid REFERENCES users(id), purpose text, hash text, expires timestamptz, tries int, PRIMARY KEY(user_id,purpose));
CREATE TABLE IF NOT EXISTS attachments(application_id uuid REFERENCES applications(id),kind text, image bytea NOT NULL, PRIMARY KEY(application_id,kind));
CREATE TABLE IF NOT EXISTS pricing(id int PRIMARY KEY CHECK(id=1),a int,b int,start_hour int,end_hour int);
INSERT INTO pricing VALUES(1,200,250,5,24) ON CONFLICT DO NOTHING;
ALTER TABLE entries ADD COLUMN IF NOT EXISTS peer text;
ALTER TABLE entries ADD COLUMN IF NOT EXISTS transfer_id uuid;
DO $$ BEGIN
 -- Si ya existe la versión 3 (pasaje de emergencia, en advance.ts), no se vuelve a poner la 2: bloquearía los movimientos REPAY.
 IF NOT EXISTS(SELECT FROM pg_constraint WHERE conrelid='entries'::regclass AND conname IN ('entry_types_v2','entry_types_v3')) THEN
 ALTER TABLE entries DROP CONSTRAINT IF EXISTS entries_type_check;
 ALTER TABLE entries ADD CONSTRAINT entry_types_v2 CHECK(type IN ('TOPUP','TRIP','SENT','RECEIVED'));
 END IF;
END $$;

ALTER TABLE applications ALTER COLUMN provider SET DEFAULT 'MANUAL';
UPDATE applications SET provider='MANUAL' WHERE provider='SIMULATED';
