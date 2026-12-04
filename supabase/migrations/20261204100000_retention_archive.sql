-- Independent preservation/retention engine. Original admin audit append-only guard is UNCHANGED.
-- Person-linked analytics are not anonymous and are deliberately excluded from this retirement policy.
begin;
do $$begin if not exists(select 1 from pg_roles where rolname='castly_archive_worker') then create role castly_archive_worker nologin noinherit nosuperuser nobypassrls nocreatedb nocreaterole noreplication;end if;end$$;
-- SECURITY PREREQUISITE: trigger-depth command guards require no attacker-created triggers.
-- PUBLIC TEMPORARY is a PostgreSQL default. A per-role REVOKE cannot override PUBLIC.
-- This database-wide change requires compatibility review before any hosted adoption;
-- application/API/worker execution identities have no legitimate temporary-table workload.
-- Owner-controlled migration/test identities retain their owner/superuser privileges.
do $$declare database_name text:=current_database();begin
 execute format('revoke temporary on database %I from public',database_name);
 execute format('revoke temporary,create on database %I from castly_archive_worker',database_name);
 if has_database_privilege('castly_archive_worker',database_name,'TEMPORARY') or has_database_privilege('castly_archive_worker',database_name,'CREATE') then raise insufficient_privilege using message='Archive role must not inherit database CREATE/TEMP privileges';end if;
 if exists(select 1 from pg_namespace n where has_schema_privilege('castly_archive_worker',n.oid,'CREATE')) then raise insufficient_privilege using message='Archive role must not inherit schema CREATE privileges';end if;
end$$;
create schema archive_private;
revoke all on schema archive_private from public,anon,authenticated;
grant usage on schema archive_private,admin_private,operations_private to castly_archive_worker;
grant usage on schema archive_private to castly_api;
create table archive_private.policy_versions(version integer primary key,anonymous_months integer not null check(anonymous_months=24),audit_years integer not null check(audit_years=3),execution_approved boolean not null default false,definition text not null,created_at timestamptz not null default clock_timestamp());
insert into archive_private.policy_versions values(1,24,3,false,'retention.archive.v1: nonpersonal scheduler-failure count values only; preserve complete immutable administrative audit metadata; no source audit DELETE',clock_timestamp());
create table archive_private.dataset_holds(id uuid primary key default gen_random_uuid(),scope text not null check(scope in('nonpersonal_operational_failure_counts','audit_metadata')),from_day date not null,until_day date not null,created_at timestamptz not null default clock_timestamp(),check(until_day>=from_day));
create table archive_private.hold_releases(hold_id uuid primary key references archive_private.dataset_holds(id),created_at timestamptz not null default clock_timestamp());
-- These dataset holds are owner/legal-custodian configuration; execution identity cannot create/release them.
-- Existing source case holds remain untouched. Archival preserves held audit records and never deletes them.
create table archive_private.runs(id uuid primary key,kind text not null check(kind in('AUDIT_ARCHIVE','ANONYMOUS_RETIREMENT')),row_limit integer not null check(row_limit between 1 and 500),dry_run boolean not null,policy_version integer not null references archive_private.policy_versions,status text not null check(status in('PREPARING','MANIFEST_READY','VERIFIED','DRY_RUN','COMPLETED','EMPTY','DISABLED','SKIPPED_BUSY')),checked_rows integer,processed_rows integer,created_at timestamptz not null default clock_timestamp(),completed_at timestamptz,
 audit_after bigint,audit_through bigint,manifest_sha256 text,expected_plaintext_sha256 text,ciphertext_sha256 text,previous_chain_sha256 text,chain_sha256 text,
 check(manifest_sha256 is null or manifest_sha256~'^[a-f0-9]{64}$'),check(expected_plaintext_sha256 is null or expected_plaintext_sha256~'^[a-f0-9]{64}$'),check(ciphertext_sha256 is null or ciphertext_sha256~'^[a-f0-9]{64}$'));
create index archive_runs_recent on archive_private.runs(created_at desc,id);
create table archive_private.manifest_rows(run_id uuid not null references archive_private.runs(id),audit_id bigint not null,row_sha256 text not null check(row_sha256~'^[a-f0-9]{64}$'),primary key(run_id,audit_id));
create table archive_private.progress(scope text primary key check(scope in('AUDIT_ARCHIVE','ANONYMOUS_RETIREMENT')),audit_after bigint not null default 0,after_day date not null default '0001-01-01',after_operation text not null default '',after_code text not null default '',completed_batches bigint not null default 0,processed_rows bigint not null default 0,chain_sha256 text not null default repeat('0',64),last_verified_at timestamptz,unresolved_artifacts bigint not null default 0 check(unresolved_artifacts>=0),updated_at timestamptz not null default clock_timestamp());
insert into archive_private.progress(scope) values('AUDIT_ARCHIVE'),('ANONYMOUS_RETIREMENT');
create table archive_private.verifications(id bigint generated always as identity primary key,run_id uuid not null references archive_private.runs(id),code text not null check(code in('VERIFIED','MISSING','INTEGRITY_FAILURE')),plaintext_sha256 text,ciphertext_sha256 text,created_at timestamptz not null default clock_timestamp());
create index archive_verifications_recent on archive_private.verifications(created_at desc,id);
create table archive_private.artifact_health(run_id uuid primary key references archive_private.runs(id),code text not null check(code in('VERIFIED','MISSING','INTEGRITY_FAILURE')),checked_at timestamptz not null default clock_timestamp());
-- Tombstones contain no retired aggregate VALUE/hash of a low-entropy value. Rebuilders must anti-join them.
create table archive_private.retired_aggregate_keys(day date not null,operation text not null,code text not null,run_id uuid not null references archive_private.runs(id),retired_at timestamptz not null default clock_timestamp(),primary key(day,operation,code));
create function archive_private.immutable_guard() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin raise insufficient_privilege using message='Archive evidence and policy history are append-only';end$$;
create trigger immutable before update or delete on archive_private.policy_versions for each row execute function archive_private.immutable_guard();
create trigger immutable before update or delete on archive_private.dataset_holds for each row execute function archive_private.immutable_guard();
create trigger immutable before update or delete on archive_private.hold_releases for each row execute function archive_private.immutable_guard();
create trigger immutable before update or delete on archive_private.manifest_rows for each row execute function archive_private.immutable_guard();
create trigger immutable before update or delete on archive_private.verifications for each row execute function archive_private.immutable_guard();
create trigger immutable before update or delete on archive_private.retired_aggregate_keys for each row execute function archive_private.immutable_guard();
create function archive_private.source_guard() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if current_user in('castly_api','castly_archive_worker') and pg_trigger_depth()<2 then raise insufficient_privilege using message='Reviewed archive source command required';end if;
 if tg_op='DELETE' then return old;end if;return new;end$$;
create trigger source_only before update or delete on archive_private.runs for each row execute function archive_private.source_guard();
create trigger source_only before update on archive_private.progress for each row execute function archive_private.source_guard();
create trigger source_only before insert on archive_private.manifest_rows for each row execute function archive_private.source_guard();
create trigger source_only before insert or update on archive_private.artifact_health for each row execute function archive_private.source_guard();
create trigger source_only before insert on archive_private.retired_aggregate_keys for each row execute function archive_private.source_guard();
create function archive_private.hold_fence() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin perform pg_advisory_xact_lock(7341001);return new;end$$;
create trigger hold_fence before insert on archive_private.dataset_holds for each row execute function archive_private.hold_fence();
create trigger release_fence before insert on archive_private.hold_releases for each row execute function archive_private.hold_fence();
create function archive_private.held(scope_ref text,source_day date) returns boolean language sql stable security invoker set search_path=pg_catalog as $$select exists(select 1 from archive_private.dataset_holds h where h.scope=scope_ref and source_day between h.from_day and h.until_day and not exists(select 1 from archive_private.hold_releases r where r.hold_id=h.id))$$;
create function archive_private.audit_canonical(a admin_private.audit) returns text language sql stable security invoker set search_path=pg_catalog set timezone='UTC' as $$select to_jsonb(a)::text$$;
create function archive_private.retirement_allowed(source_day date) returns boolean language sql stable security invoker set search_path=pg_catalog as $$select current_user='castly_archive_worker' and pg_trigger_depth()>0 and exists(select 1 from archive_private.runs r join archive_private.policy_versions p on p.version=r.policy_version where r.id=nullif(current_setting('request.archive.retirement_run',true),'')::uuid and r.kind='ANONYMOUS_RETIREMENT' and r.status='PREPARING' and not r.dry_run and p.execution_approved and source_day<((statement_timestamp() at time zone 'UTC')::date-make_interval(months=>p.anonymous_months))::date) and not archive_private.held('nonpersonal_operational_failure_counts',source_day)$$;
create function archive_private.aggregate_retired() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if current_user='castly_archive_worker' then
  if not archive_private.retirement_allowed(old.day) then raise insufficient_privilege using message='Eligible bounded retirement command required';end if;
  insert into archive_private.retired_aggregate_keys(day,operation,code,run_id) values(old.day,old.operation,old.code,nullif(current_setting('request.archive.retirement_run',true),'')::uuid) on conflict(day,operation,code) do nothing;
 end if;return old;end$$;
create trigger reviewed_retirement before delete on operations_private.failure_counts for each row execute function archive_private.aggregate_retired();
create function archive_private.prepare() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare p archive_private.policy_versions;begin
 if current_user<>'castly_archive_worker' then raise insufficient_privilege using message='Dedicated archive execution identity required';end if;
 select * into strict p from archive_private.policy_versions order by version desc limit 1;new.policy_version:=p.version;
 if not p.execution_approved then new.status:='DISABLED';new.completed_at:=clock_timestamp();return new;end if;
 if not pg_try_advisory_xact_lock(7341001) then new.status:='SKIPPED_BUSY';new.completed_at:=clock_timestamp();return new;end if;
 if new.kind='AUDIT_ARCHIVE' and exists(select 1 from archive_private.runs r where r.kind='AUDIT_ARCHIVE' and r.status='MANIFEST_READY') then new.status:='SKIPPED_BUSY';new.completed_at:=clock_timestamp();return new;end if;
 new.status:='PREPARING';return new;end$$;
create function archive_private.process() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare progress_row archive_private.progress;p archive_private.policy_versions;candidate record;checked integer:=0;removed integer:=0;affected integer:=0;manifest text;plain text;last_day date;last_operation text;last_code text;begin
 if new.status<>'PREPARING' then return new;end if;
 select * into progress_row from archive_private.progress where scope=new.kind for update skip locked;
 if not found then update archive_private.runs set status='SKIPPED_BUSY',completed_at=clock_timestamp() where id=new.id;return new;end if;
 select * into strict p from archive_private.policy_versions where version=new.policy_version;
 if new.kind='AUDIT_ARCHIVE' then
  insert into archive_private.manifest_rows(run_id,audit_id,row_sha256) select new.id,a.id,encode(sha256(convert_to(archive_private.audit_canonical(a),'UTF8')),'hex') from admin_private.audit a where a.id>progress_row.audit_after order by a.id limit new.row_limit;
  select count(*),max(audit_id),encode(sha256(convert_to(coalesce(string_agg(audit_id||':'||row_sha256,E'\n' order by audit_id),''),'UTF8')),'hex') into checked,new.audit_through,manifest from archive_private.manifest_rows where run_id=new.id;
  if checked=0 then update archive_private.runs set status='EMPTY',checked_rows=0,processed_rows=0,completed_at=clock_timestamp() where id=new.id;return new;end if;
  select string_agg(archive_private.audit_canonical(a),E'\n' order by a.id)||E'\n' into plain from archive_private.manifest_rows m join admin_private.audit a on a.id=m.audit_id where m.run_id=new.id;
  if octet_length(plain)>1048576 then raise program_limit_exceeded using message='Archive batch exceeds byte budget; use fewer rows';end if;
  update archive_private.runs set status=case when new.dry_run then 'DRY_RUN' else 'MANIFEST_READY' end,checked_rows=checked,processed_rows=0,audit_after=progress_row.audit_after,audit_through=new.audit_through,manifest_sha256=manifest,expected_plaintext_sha256=encode(sha256(convert_to(plain,'UTF8')),'hex'),previous_chain_sha256=progress_row.chain_sha256,completed_at=case when new.dry_run then clock_timestamp() end where id=new.id;
 else
  last_day:=progress_row.after_day;last_operation:=progress_row.after_operation;last_code:=progress_row.after_code;
  perform set_config('request.archive.retirement_run',new.id::text,true);
  for candidate in select day,operation,code from operations_private.failure_counts where day<((statement_timestamp() at time zone 'UTC')::date-make_interval(months=>p.anonymous_months))::date and(day,operation,code)>(progress_row.after_day,progress_row.after_operation,progress_row.after_code) order by day,operation,code limit new.row_limit loop
   checked:=checked+1;last_day:=candidate.day;last_operation:=candidate.operation;last_code:=candidate.code;
   if archive_private.held('nonpersonal_operational_failure_counts',candidate.day) then continue;end if;
   if not new.dry_run then delete from operations_private.failure_counts where day=candidate.day and operation=candidate.operation and code=candidate.code;get diagnostics affected=row_count;removed:=removed+affected;end if;
  end loop;
  update archive_private.runs set status=case when new.dry_run then 'DRY_RUN' else 'COMPLETED' end,checked_rows=checked,processed_rows=removed,completed_at=clock_timestamp() where id=new.id;
  if not new.dry_run then update archive_private.progress set after_day=case when checked=0 then '0001-01-01'::date else last_day end,after_operation=case when checked=0 then '' else last_operation end,after_code=case when checked=0 then '' else last_code end,completed_batches=completed_batches+1,processed_rows=processed_rows+removed,updated_at=clock_timestamp() where scope=new.kind;end if;
 end if;return new;end$$;
create trigger prepare before insert on archive_private.runs for each row execute function archive_private.prepare();
create trigger process after insert on archive_private.runs for each row execute function archive_private.process();
create function archive_private.verified() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare command archive_private.runs;prior text;chain text;begin
 if current_user<>'castly_archive_worker' then raise insufficient_privilege using message='Dedicated archive verification identity required';end if;
 select * into strict command from archive_private.runs where id=new.run_id for update;
 if command.kind<>'AUDIT_ARCHIVE' or command.status not in('MANIFEST_READY','VERIFIED') then raise check_violation using message='Prepared archive manifest required';end if;
 select code into prior from archive_private.artifact_health where run_id=new.run_id;
 if new.code='VERIFIED' then
  if new.plaintext_sha256 is distinct from command.expected_plaintext_sha256 or new.ciphertext_sha256 !~ '^[a-f0-9]{64}$' then raise check_violation using message='Verified archive digests do not match immutable source manifest';end if;
  if command.status='MANIFEST_READY' then
   if not exists(select 1 from archive_private.progress where scope='AUDIT_ARCHIVE' and audit_after=command.audit_after and chain_sha256=command.previous_chain_sha256) then raise serialization_failure using message='Archive checkpoint changed; retry reviewed batch';end if;
   chain:=encode(sha256(convert_to(command.previous_chain_sha256||':'||command.manifest_sha256||':'||new.ciphertext_sha256||':'||new.plaintext_sha256||':'||command.id||':'||command.policy_version,'UTF8')),'hex');
   update archive_private.runs set status='VERIFIED',ciphertext_sha256=new.ciphertext_sha256,chain_sha256=chain,processed_rows=checked_rows,completed_at=clock_timestamp() where id=new.run_id;
   update archive_private.progress set audit_after=command.audit_through,chain_sha256=chain,completed_batches=completed_batches+1,processed_rows=processed_rows+command.checked_rows,last_verified_at=clock_timestamp(),updated_at=clock_timestamp() where scope='AUDIT_ARCHIVE';
  elsif new.ciphertext_sha256 is distinct from command.ciphertext_sha256 then raise check_violation using message='Immutable archive ciphertext differs from recorded proof';end if;
 end if;
 insert into archive_private.artifact_health(run_id,code) values(new.run_id,new.code) on conflict(run_id) do update set code=excluded.code,checked_at=clock_timestamp();
 update archive_private.progress set unresolved_artifacts=unresolved_artifacts+case when new.code<>'VERIFIED' and (prior is null or prior='VERIFIED') then 1 when new.code='VERIFIED' and prior is not null and prior<>'VERIFIED' then -1 else 0 end,last_verified_at=case when new.code='VERIFIED' then clock_timestamp() else last_verified_at end,updated_at=clock_timestamp() where scope='AUDIT_ARCHIVE';
 return new;end$$;
create trigger verify before insert on archive_private.verifications for each row execute function archive_private.verified();
-- Explicit narrow source privileges. In particular: NO INSERT/UPDATE/DELETE on admin audit.
grant select on admin_private.audit to castly_archive_worker;
create policy archival_preservation on admin_private.audit for select to castly_archive_worker using(true);
grant select,delete on operations_private.failure_counts to castly_archive_worker;
create policy anonymous_retention_read on operations_private.failure_counts for select to castly_archive_worker using(true);
create policy anonymous_retention_delete on operations_private.failure_counts for delete to castly_archive_worker using(archive_private.retirement_allowed(day));
do $$declare t text;begin foreach t in array array['policy_versions','dataset_holds','hold_releases','runs','manifest_rows','progress','verifications','artifact_health','retired_aggregate_keys'] loop
 execute format('alter table archive_private.%I enable row level security',t);execute format('revoke all on archive_private.%I from public,anon,authenticated',t);
 execute format('grant select on archive_private.%I to castly_archive_worker',t);execute format('create policy worker_read on archive_private.%I for select to castly_archive_worker using(true)',t);
end loop;end$$;
grant insert(id,kind,row_limit,dry_run),update(status,checked_rows,processed_rows,completed_at,audit_after,audit_through,manifest_sha256,expected_plaintext_sha256,ciphertext_sha256,previous_chain_sha256,chain_sha256) on archive_private.runs to castly_archive_worker;
grant insert(run_id,audit_id,row_sha256) on archive_private.manifest_rows to castly_archive_worker;
grant update(audit_after,after_day,after_operation,after_code,completed_batches,processed_rows,chain_sha256,last_verified_at,unresolved_artifacts,updated_at) on archive_private.progress to castly_archive_worker;
grant insert(run_id,code,plaintext_sha256,ciphertext_sha256) on archive_private.verifications to castly_archive_worker;
grant usage on sequence archive_private.verifications_id_seq to castly_archive_worker;
grant insert(run_id,code),update(code,checked_at) on archive_private.artifact_health to castly_archive_worker;
grant insert(day,operation,code,run_id) on archive_private.retired_aggregate_keys to castly_archive_worker;
create policy worker_append on archive_private.runs for insert to castly_archive_worker with check(true);
create policy source_update on archive_private.runs for update to castly_archive_worker using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy source_append on archive_private.manifest_rows for insert to castly_archive_worker with check(pg_trigger_depth()>0);
create policy source_update on archive_private.progress for update to castly_archive_worker using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy worker_append on archive_private.verifications for insert to castly_archive_worker with check(true);
create policy source_append on archive_private.artifact_health for insert to castly_archive_worker with check(pg_trigger_depth()>0);
create policy source_update on archive_private.artifact_health for update to castly_archive_worker using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy source_append on archive_private.retired_aggregate_keys for insert to castly_archive_worker with check(pg_trigger_depth()>0);
grant select(version,anonymous_months,audit_years,execution_approved,definition,created_at) on archive_private.policy_versions to castly_api;
grant select(id,kind,row_limit,dry_run,policy_version,status,checked_rows,processed_rows,created_at,completed_at) on archive_private.runs to castly_api;
grant select(scope,completed_batches,processed_rows,last_verified_at,unresolved_artifacts,updated_at) on archive_private.progress to castly_api;
grant select(id,scope,from_day,until_day,created_at) on archive_private.dataset_holds to castly_api;
grant select(hold_id,created_at) on archive_private.hold_releases to castly_api;
grant select(run_id,code,checked_at) on archive_private.artifact_health to castly_api;
do $$declare t text;begin foreach t in array array['policy_versions','runs','progress','dataset_holds','hold_releases','artifact_health'] loop execute format('create policy privacy_read on archive_private.%I for select to castly_api using(private.admin_permission(''privacy.read''))',t);end loop;end$$;
revoke all on all functions in schema archive_private from public,anon,authenticated,castly_api,castly_archive_worker;
grant execute on function archive_private.held(text,date),archive_private.audit_canonical(admin_private.audit),archive_private.retirement_allowed(date) to castly_archive_worker;
commit;
