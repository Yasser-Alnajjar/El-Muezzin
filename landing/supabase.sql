-- Public download settings table for the Muezzin landing page.
-- Run it once from the Supabase Dashboard -> SQL Editor.
-- Never store secret settings here: every row in this table is publicly readable.

create table if not exists public.app_settings (
  key        text primary key,
  value      text not null,
  updated_at timestamptz not null default now()
);

-- Update updated_at automatically when the value changes
create or replace function public.touch_app_settings()
returns trigger language plpgsql as $$
begin
  new.updated_at = now();
  return new;
end $$;

drop trigger if exists app_settings_touch on public.app_settings;
create trigger app_settings_touch
  before update on public.app_settings
  for each row execute function public.touch_app_settings();

-- RLS: read-only, and only the public download keys
alter table public.app_settings enable row level security;

drop policy if exists "public read download settings" on public.app_settings;
create policy "public read download settings"
  on public.app_settings
  for select
  to anon, authenticated
  using (key in ('download_url', 'app_version', 'apk_size'));

-- There are no insert/update/delete policies, so visitors cannot modify anything.
-- We revoke privileges explicitly as an extra layer of protection.
revoke all on public.app_settings from anon, authenticated;
grant select on public.app_settings to anon, authenticated;

-- Initial values (change the URL to the real APK link).
insert into public.app_settings (key, value) values
  ('download_url', 'https://example.com/El-Muezzin.apk'),
  ('app_version',  '1.0.0'),
  ('apk_size',     '12 MB')
on conflict (key) do nothing;
