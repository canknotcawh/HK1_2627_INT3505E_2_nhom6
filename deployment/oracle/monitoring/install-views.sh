#!/bin/bash
# One-time additive migration on the staging SigNoz v6 schema.
set -euo pipefail
umask 077
psql() {
  sudo docker exec -i signoz-metastore-postgres-0 sh -c 'psql -XqAt -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
}
base=01a27eb8-d634-72c5-9fc9-9f3b0f846701
cd "$(dirname "$0")"
mkdir -p state
psql <<SQL | python3 views.py >state/views.ndjson
select data from dashboard where id='$base' and data::json#>>'{metadata,schemaVersion}'='v6';
select data from rule where deleted=0 and data::json->>'alert'='[Staging] Probe ngừng gửi dữ liệu';
SQL
test "$(wc -l < state/views.ndjson)" -eq 12
{
cat <<'SQL'
begin;
set local lock_timeout='5s';
create temp table payload(doc jsonb);
copy payload from stdin with (format csv,quote E'\x01',delimiter E'\x02');
SQL
cat state/views.ndjson
cat <<SQL
\.
insert into dashboard(id,name,data,created_at,updated_at,created_by,updated_by,locked,org_id,source)
select doc->>'id','lms-'||(doc->>'id'),(doc->'data')::text,now(),now(),d.created_by,d.updated_by,false,d.org_id,'user'
from payload,dashboard d where d.id='$base' and doc->>'kind'='dashboard'
on conflict(id) do update set data=excluded.data,updated_at=now();
insert into rule(id,data,created_at,updated_at,created_by,updated_by,deleted,org_id)
select doc->>'id',(doc->'data')::text,now(),now(),d.created_by,d.updated_by,0,d.org_id
from payload,dashboard d where d.id='$base' and doc->>'kind'='rule'
on conflict(id) do update set data=excluded.data,updated_at=now();
select id,data::json#>>'{spec,display,name}' from dashboard where id in(select doc->>'id' from payload);
select count(*) from rule where id in(select doc->>'id' from payload);
commit;
SQL
} | psql
