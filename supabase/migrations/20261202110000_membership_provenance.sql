begin;
-- Classification metadata is not an entitlement grant or evidence of a monetary transaction.
create table billing_private.campaign_definitions(
 id text primary key,classification text not null check(classification='YEAR_ONE_PROMOTIONAL'),
 months integer not null check(months=12),entitlement text not null check(entitlement='creator_pro'),
 source_contract text not null,installed_at timestamptz not null default clock_timestamp());
insert into billing_private.campaign_definitions values('founding-year-one-v1','YEAR_ONE_PROMOTIONAL',12,'creator_pro','Existing independently reviewed founding promotion; explicit prospective campaign assertion only',clock_timestamp());
alter table billing_private.campaign_definitions enable row level security;
revoke all on billing_private.campaign_definitions from public,anon,authenticated;
grant select on billing_private.campaign_definitions to castly_api;
create policy campaign_read on billing_private.campaign_definitions for select to castly_api using(pg_trigger_depth()>0 or (select private.admin_permission('finance.read')));
create table billing_private.membership_provenance(
 grant_id uuid primary key,user_id uuid not null,entitlement text not null,source_kind text not null,
 classification text not null check(classification in('PAID_VERIFIED','YEAR_ONE_PROMOTIONAL','COMPLIMENTARY','TRIAL','LEGACY','UNKNOWN')),
 provenance text not null check(provenance in('SOURCE_LEGACY','APPROVED_CAMPAIGN','NO_VERIFIED_CLASSIFICATION')),
 campaign_id text references billing_private.campaign_definitions(id),claim_id uuid,
 source_fingerprint text not null check(source_fingerprint ~ '^[a-f0-9]{64}$'),provider_ref text not null check(provider_ref ~ '^[a-f0-9]{64}$'),
 starts_at timestamptz not null,expires_at timestamptz,revoked_at timestamptz,observed_at timestamptz not null default clock_timestamp(),
 check((classification='YEAR_ONE_PROMOTIONAL' and provenance='APPROVED_CAMPAIGN' and campaign_id is not null and claim_id is not null) or(classification='LEGACY' and provenance='SOURCE_LEGACY' and campaign_id is null and claim_id is null) or(classification='UNKNOWN' and provenance='NO_VERIFIED_CLASSIFICATION' and campaign_id is null and claim_id is null)));
create index membership_class_keyset on billing_private.membership_provenance(classification,grant_id);
create index membership_provider on billing_private.membership_provenance(provider_ref,grant_id);
create index membership_expiry on billing_private.membership_provenance(expires_at,grant_id) where revoked_at is null;
alter table billing_private.membership_provenance enable row level security;
revoke all on billing_private.membership_provenance from public,anon,authenticated;
grant select,insert,delete on billing_private.membership_provenance to castly_api;
grant update(user_id,entitlement,source_kind,classification,provenance,campaign_id,claim_id,source_fingerprint,provider_ref,starts_at,expires_at,revoked_at,observed_at) on billing_private.membership_provenance to castly_api;
create policy membership_read on billing_private.membership_provenance for select to castly_api using(pg_trigger_depth()>0 or (select private.admin_permission('finance.read')));
create policy membership_insert on billing_private.membership_provenance for insert to castly_api with check(pg_trigger_depth()>0);
create policy membership_update on billing_private.membership_provenance for update to castly_api using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy membership_delete on billing_private.membership_provenance for delete to castly_api using(pg_trigger_depth()>0);
create trigger source_only before insert or update or delete on billing_private.membership_provenance for each row execute function engagement_private.operational_metadata_guard();
create function billing_private.membership_project() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$declare prior billing_private.membership_provenance;c text:='UNKNOWN';p text:='NO_VERIFIED_CLASSIFICATION';campaign text;claim uuid;fingerprint text;provider text;definition billing_private.campaign_definitions;begin
 if tg_op='DELETE' then delete from billing_private.membership_provenance where grant_id=old.id;return old;end if;
 fingerprint:=encode(sha256(convert_to(new.source||':'||new.source_key||':'||new.user_id||':'||new.entitlement,'UTF8')),'hex');
 provider:=case when new.source='google_play' and new.source_key ~ '^google:[a-f0-9]{64}$' then substring(new.source_key from 8) else encode(sha256(convert_to(new.source_key,'UTF8')),'hex') end;
 select * into prior from billing_private.membership_provenance where grant_id=new.id;
 if prior.source_fingerprint=fingerprint then c:=prior.classification;p:=prior.provenance;campaign:=prior.campaign_id;claim:=prior.claim_id;
  if c='YEAR_ONE_PROMOTIONAL' and new.expires_at is distinct from new.starts_at+interval '12 months' then c:='UNKNOWN';p:='NO_VERIFIED_CLASSIFICATION';campaign:=null;claim:=null;end if;
 elsif new.source='legacy' then c:='LEGACY';p:='SOURCE_LEGACY';
 elsif new.source='promotion' and new.source_key ~ '^promotion:[a-f0-9-]{36}$' and current_setting('castly.membership.campaign',true)='founding-year-one-v1' and private.is_subscription_admin() then
  select * into definition from billing_private.campaign_definitions where id='founding-year-one-v1';
  claim:=substring(new.source_key from 11)::uuid;
  if definition.id is not null and new.entitlement=definition.entitlement and new.expires_at=new.starts_at+make_interval(months=>definition.months)
   and exists(select 1 from public.promotion_claims q where q.id=claim and q.user_id=new.user_id and q.status='approved' and q.reviewer_id=private.request_user_id() and q.reviewer_id<>q.user_id and q.reviewed_at is not null)
  then c:=definition.classification;p:='APPROVED_CAMPAIGN';campaign:=definition.id;else claim:=null;end if;
 end if;
 insert into billing_private.membership_provenance(grant_id,user_id,entitlement,source_kind,classification,provenance,campaign_id,claim_id,source_fingerprint,provider_ref,starts_at,expires_at,revoked_at)
 values(new.id,new.user_id,new.entitlement,new.source,c,p,campaign,claim,fingerprint,provider,new.starts_at,new.expires_at,new.revoked_at)
 on conflict(grant_id) do update set user_id=excluded.user_id,entitlement=excluded.entitlement,source_kind=excluded.source_kind,classification=excluded.classification,provenance=excluded.provenance,campaign_id=excluded.campaign_id,claim_id=excluded.claim_id,source_fingerprint=excluded.source_fingerprint,provider_ref=excluded.provider_ref,starts_at=excluded.starts_at,expires_at=excluded.expires_at,revoked_at=excluded.revoked_at,observed_at=clock_timestamp();
 return new;end$$;
revoke all on function billing_private.membership_project() from public,anon,authenticated,castly_api;
-- Historical source labels are preserved; past promotion/Google classifications are not invented.
insert into billing_private.membership_provenance(grant_id,user_id,entitlement,source_kind,classification,provenance,source_fingerprint,provider_ref,starts_at,expires_at,revoked_at)
 select id,user_id,entitlement,source,case when source='legacy' then 'LEGACY' else 'UNKNOWN' end,case when source='legacy' then 'SOURCE_LEGACY' else 'NO_VERIFIED_CLASSIFICATION' end,
 encode(sha256(convert_to(source||':'||source_key||':'||user_id||':'||entitlement,'UTF8')),'hex'),case when source='google_play' and source_key ~ '^google:[a-f0-9]{64}$' then substring(source_key from 8) else encode(sha256(convert_to(source_key,'UTF8')),'hex') end,starts_at,expires_at,revoked_at from public.subscription_grants;
create trigger membership_provenance after insert or update or delete on public.subscription_grants for each row execute function billing_private.membership_project();
commit;
