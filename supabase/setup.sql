-- Way of the Dragon: chạy 1 lần trong Supabase → SQL Editor → New query → Run
create table if not exists public.tasks (
  user_id    uuid    not null default auth.uid() references auth.users(id) on delete cascade,
  id         text    not null,
  data       jsonb   not null,
  updated_at bigint  not null,
  deleted    boolean not null default false,
  primary key (user_id, id)
);

alter table public.tasks enable row level security;

drop policy if exists "own rows" on public.tasks;
create policy "own rows" on public.tasks
  for all to authenticated
  using (user_id = (select auth.uid()))
  with check (user_id = (select auth.uid()));

-- Ghi nhiều việc một lúc; bản mới hơn (updated_at lớn hơn) mới được ghi đè
create or replace function public.upsert_tasks(rows jsonb)
returns void
language sql
security invoker
set search_path = public
as $$
  insert into public.tasks (user_id, id, data, updated_at, deleted)
  select auth.uid(), r->>'id', r->'data', (r->>'updated_at')::bigint, coalesce((r->>'deleted')::boolean, false)
  from jsonb_array_elements(rows) as r
  on conflict (user_id, id) do update
    set data = excluded.data, updated_at = excluded.updated_at, deleted = excluded.deleted
    where public.tasks.updated_at < excluded.updated_at;
$$;

revoke execute on function public.upsert_tasks(jsonb) from public, anon;
grant execute on function public.upsert_tasks(jsonb) to authenticated;

-- Cập nhật tức thời giữa các thiết bị
do $$ begin
  alter publication supabase_realtime add table public.tasks;
exception when duplicate_object then null; end $$;
