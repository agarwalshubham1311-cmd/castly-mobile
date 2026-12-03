-- Current public-category/public-region stock. No private location or historical supply inference.
begin;
create table marketplace_private.supply_facts(
 talent_id uuid primary key,category_id text not null,public_region text not null,
 published boolean not null,hidden_until timestamptz not null,observed_at timestamptz not null default clock_timestamp());
create index supply_published_cursor on marketplace_private.supply_facts(talent_id) where published;
alter table marketplace_private.supply_facts enable row level security;
revoke all on marketplace_private.supply_facts from public,anon,authenticated;
grant select,delete on marketplace_private.supply_facts to castly_api;
grant insert(talent_id,category_id,public_region,published,hidden_until),update(category_id,public_region,published,hidden_until,observed_at) on marketplace_private.supply_facts to castly_api;
create policy supply_read on marketplace_private.supply_facts for select to castly_api using(pg_trigger_depth()>0 or (select private.admin_permission('analytics.read')));
create policy supply_insert on marketplace_private.supply_facts for insert to castly_api with check(pg_trigger_depth()>0);
create policy supply_update on marketplace_private.supply_facts for update to castly_api using(pg_trigger_depth()>0) with check(pg_trigger_depth()>0);
create policy supply_delete on marketplace_private.supply_facts for delete to castly_api using(pg_trigger_depth()>0);
create trigger source_only before insert or update or delete on marketplace_private.supply_facts for each row execute function private.admin_read_model_guard();
create function marketplace_private.observe_supply() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if tg_op='DELETE' then delete from marketplace_private.supply_facts where talent_id=old.id;return old;end if;
 insert into marketplace_private.supply_facts(talent_id,category_id,public_region,published,hidden_until)
 values(new.id,new.category_id,new.city,new.published,coalesce((select discovery_until from enforcement_private.capabilities where user_id=new.id),'-infinity'::timestamptz))
 on conflict(talent_id) do update set category_id=excluded.category_id,public_region=excluded.public_region,published=excluded.published,hidden_until=excluded.hidden_until,observed_at=clock_timestamp();return new;
end$$;
create function marketplace_private.observe_supply_restriction() returns trigger language plpgsql security invoker set search_path=pg_catalog as $$begin
 if tg_op='DELETE' then update marketplace_private.supply_facts set hidden_until='-infinity',observed_at=clock_timestamp() where talent_id=old.user_id;return old;end if;
 update marketplace_private.supply_facts set hidden_until=new.discovery_until,observed_at=clock_timestamp() where talent_id=new.user_id;return new;
end$$;
revoke all on function marketplace_private.observe_supply(),marketplace_private.observe_supply_restriction() from public,anon,authenticated,castly_api;
create trigger marketplace_supply after insert or update or delete on public.talent_profiles for each row execute function marketplace_private.observe_supply();
create trigger marketplace_supply after insert or update or delete on enforcement_private.capabilities for each row execute function marketplace_private.observe_supply_restriction();
insert into marketplace_private.supply_facts(talent_id,category_id,public_region,published,hidden_until)
 select p.id,p.category_id,p.city,p.published,coalesce(c.discovery_until,'-infinity'::timestamptz) from public.talent_profiles p left join enforcement_private.capabilities c on c.user_id=p.id;
commit;
