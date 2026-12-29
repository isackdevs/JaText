-- JaText schema: run in Supabase SQL Editor or via migration
-- Tables ---------------------------------------------------------------

create table if not exists public.profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  full_name text,
  email text,
  avatar_url text,
  username text,
  username_changed_at timestamptz,
  bio text,
  pronouns text,
  banner_url text,
  created_at timestamptz not null default now()
);

create unique index if not exists profiles_username_key
  on public.profiles (lower(username)) where username is not null;

create table if not exists public.conversations (
  id uuid primary key default gen_random_uuid(),
  created_at timestamptz not null default now(),
  last_message_at timestamptz not null default now()
);

create table if not exists public.conversation_participants (
  conversation_id uuid not null references public.conversations(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  joined_at timestamptz not null default now(),
  primary key (conversation_id, user_id)
);

create table if not exists public.messages (
  id uuid primary key default gen_random_uuid(),
  conversation_id uuid not null references public.conversations(id) on delete cascade,
  sender_id uuid not null references public.profiles(id) on delete cascade,
  content text not null,
  created_at timestamptz not null default now()
);

create table if not exists public.friend_requests (
  id uuid primary key default gen_random_uuid(),
  sender_id uuid not null references public.profiles(id) on delete cascade,
  receiver_id uuid not null references public.profiles(id) on delete cascade,
  status text not null default 'pending',
  created_at timestamptz not null default now(),
  constraint friend_requests_status check (status in ('pending','accepted','declined'))
);

create unique index if not exists friend_requests_unique_pending
  on public.friend_requests (sender_id, receiver_id) where status = 'pending';
create index if not exists friend_requests_receiver_idx
  on public.friend_requests (receiver_id, status);

create table if not exists public.friends (
  user_id uuid not null references public.profiles(id) on delete cascade,
  friend_id uuid not null references public.profiles(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (user_id, friend_id)
);

create index if not exists messages_conversation_idx on public.messages (conversation_id, created_at);
create index if not exists participants_user_idx on public.conversation_participants (user_id);

-- Row Level Security ----------------------------------------------------
-- IMPORTANT: membership checks go through the SECURITY DEFINER helper
-- public.is_participant. A policy that queries its own table recursively
-- raises "infinite recursion detected in policy" (42P17).

alter table public.profiles enable row level security;
alter table public.conversations enable row level security;
alter table public.conversation_participants enable row level security;
alter table public.messages enable row level security;
alter table public.friend_requests enable row level security;
alter table public.friends enable row level security;

create or replace function public.is_participant(p_conv uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
  select exists (
    select 1 from public.conversation_participants cp
    where cp.conversation_id = p_conv
      and cp.user_id = auth.uid()
  );
$$;

create policy "profiles_select" on public.profiles
  for select using (true);
create policy "profiles_insert_own" on public.profiles
  for insert with check (auth.uid() = id);
create policy "profiles_update_own" on public.profiles
  for update using (auth.uid() = id);

create policy "conversations_select" on public.conversations
  for select using (public.is_participant(id));
create policy "conversations_insert" on public.conversations
  for insert with check (public.is_participant(id));
create policy "conversations_update" on public.conversations
  for update using (public.is_participant(id));

create policy "participants_select" on public.conversation_participants
  for select using (public.is_participant(conversation_id));
create policy "participants_insert_own" on public.conversation_participants
  for insert with check (auth.uid() = user_id);
create policy "participants_delete_own" on public.conversation_participants
  for delete using (auth.uid() = user_id);

create policy "messages_select" on public.messages
  for select using (public.is_participant(conversation_id));
create policy "messages_insert" on public.messages
  for insert with check (
    auth.uid() = sender_id and public.is_participant(conversation_id)
  );

create policy "fr_select" on public.friend_requests
  for select using (auth.uid() = sender_id or auth.uid() = receiver_id);
create policy "fr_insert" on public.friend_requests
  for insert with check (auth.uid() = sender_id and sender_id <> receiver_id);
create policy "fr_update" on public.friend_requests
  for update using (auth.uid() = receiver_id);
create policy "fr_delete" on public.friend_requests
  for delete using (auth.uid() = sender_id or auth.uid() = receiver_id);

create policy "friends_select" on public.friends
  for select using (auth.uid() = user_id or auth.uid() = friend_id);
create policy "friends_insert" on public.friends
  for insert with check (auth.uid() = user_id);
create policy "friends_delete" on public.friends
  for delete using (auth.uid() = user_id or auth.uid() = friend_id);

-- Trigger: sync new Google auth users into public.profiles --------------

create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer set search_path = public
as $$
begin
  insert into public.profiles (id, full_name, email, avatar_url)
  values (
    new.id,
    coalesce(new.raw_user_meta_data->>'full_name', new.raw_user_meta_data->>'name', ''),
    coalesce(new.email, ''),
    coalesce(new.raw_user_meta_data->>'avatar_url', new.raw_user_meta_data->>'picture', '')
  )
  on conflict (id) do nothing;
  return new;
end;
$$;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
  after insert on auth.users
  for each row execute procedure public.handle_new_user();

-- RPCs -------------------------------------------------------------------

-- Set or change the username. First set is free; afterwards a 5 day
-- cooldown applies between changes.
create or replace function public.set_username(p_username text)
returns void
language plpgsql
security definer set search_path = public
as $$
declare
  me uuid := auth.uid();
  changed_at timestamptz;
  clean text := lower(btrim(p_username));
begin
  if me is null then
    raise exception 'Not authenticated';
  end if;
  if clean !~ '^[a-z0-9_]{3,20}$' then
    raise exception 'Username must be 3 to 20 characters: letters, numbers, underscores only';
  end if;
  select username_changed_at into changed_at
  from public.profiles where id = me for update;
  if changed_at is not null and now() - changed_at < interval '5 days' then
    raise exception 'You can change your username again in % days',
      ceil((interval '5 days' - (now() - changed_at)) / interval '1 day');
  end if;
  if exists (
    select 1 from public.profiles p
    where lower(p.username) = clean and p.id <> me
  ) then
    raise exception 'That username is taken';
  end if;
  update public.profiles
  set username = clean, username_changed_at = now()
  where id = me;
end;
$$;

-- Friend requests ---------------------------------------------------------

create or replace function public.send_friend_request(p_receiver uuid)
returns void
language plpgsql
security definer set search_path = public
as $$
declare
  me uuid := auth.uid();
begin
  if me is null then
    raise exception 'Not authenticated';
  end if;
  if p_receiver = me then
    raise exception 'You cannot add yourself';
  end if;
  if exists (
    select 1 from public.friends f
    where f.user_id = me and f.friend_id = p_receiver
  ) then
    raise exception 'You are already friends';
  end if;
  if exists (
    select 1 from public.friend_requests r
    where r.status = 'pending'
      and (
        (r.sender_id = me and r.receiver_id = p_receiver)
        or (r.sender_id = p_receiver and r.receiver_id = me)
      )
  ) then
    raise exception 'A request is already pending';
  end if;
  insert into public.friend_requests (sender_id, receiver_id)
  values (me, p_receiver);
end;
$$;

create or replace function public.respond_friend_request(
  p_request uuid,
  p_accept boolean
)
returns void
language plpgsql
security definer set search_path = public
as $$
declare
  me uuid := auth.uid();
  r record;
begin
  if me is null then
    raise exception 'Not authenticated';
  end if;
  select * into r from public.friend_requests
  where id = p_request and status = 'pending';
  if r.id is null then
    raise exception 'Request not found';
  end if;
  if r.receiver_id <> me then
    raise exception 'Not your request';
  end if;
  if p_accept then
    update public.friend_requests set status = 'accepted' where id = p_request;
    insert into public.friends (user_id, friend_id)
    values (me, r.sender_id), (r.sender_id, me)
    on conflict do nothing;
  else
    update public.friend_requests set status = 'declined' where id = p_request;
  end if;
end;
$$;

-- 1-on-1 conversations: friends only --------------------------------------

create or replace function public.get_or_create_conversation(other_user uuid)
returns uuid
language plpgsql
security definer set search_path = public
as $$
declare
  conv_id uuid;
  me uuid := auth.uid();
begin
  if me is null then
    raise exception 'Not authenticated';
  end if;
  if other_user = me then
    raise exception 'Cannot start a conversation with yourself';
  end if;
  if not exists (
    select 1 from public.friends f
    where f.user_id = me and f.friend_id = other_user
  ) then
    raise exception 'You can only chat with friends';
  end if;

  select cp1.conversation_id into conv_id
  from public.conversation_participants cp1
  join public.conversation_participants cp2
    on cp1.conversation_id = cp2.conversation_id
  where cp1.user_id = me and cp2.user_id = other_user
  limit 1;

  if conv_id is null then
    insert into public.conversations (last_message_at) values (now())
      returning id into conv_id;
    insert into public.conversation_participants (conversation_id, user_id)
      values (conv_id, me), (conv_id, other_user);
  end if;

  return conv_id;
end;
$$;

-- Trigger: bump conversations.last_message_at on new message ------------

create or replace function public.handle_new_message()
returns trigger
language plpgsql
security definer set search_path = public
as $$
begin
  update public.conversations
  set last_message_at = new.created_at
  where id = new.conversation_id;
  return new;
end;
$$;

drop trigger if exists on_message_created on public.messages;
create trigger on_message_created
  after insert on public.messages
  for each row execute procedure public.handle_new_message();

-- Storage: public avatar bucket, per-user write access --------------------

insert into storage.buckets (id, name, public)
values ('avatars', 'avatars', true)
on conflict (id) do nothing;

drop policy if exists "avatars_read" on storage.objects;
create policy "avatars_read" on storage.objects
  for select using (bucket_id = 'avatars');
drop policy if exists "avatars_write" on storage.objects;
create policy "avatars_write" on storage.objects
  for insert with check (
    bucket_id = 'avatars'
    and (storage.foldername(name))[1] = auth.uid()::text
  );
drop policy if exists "avatars_update" on storage.objects;
create policy "avatars_update" on storage.objects
  for update using (
    bucket_id = 'avatars'
    and (storage.foldername(name))[1] = auth.uid()::text
  );
drop policy if exists "avatars_delete" on storage.objects;
create policy "avatars_delete" on storage.objects
  for delete using (
    bucket_id = 'avatars'
    and (storage.foldername(name))[1] = auth.uid()::text
  );

-- Realtime: stream messages, profiles, and friend requests ---------------

do $$
begin
  if not exists (
    select 1 from pg_publication_tables
    where pubname = 'supabase_realtime'
      and schemaname = 'public' and tablename = 'messages'
  ) then
    alter publication supabase_realtime add table public.messages;
  end if;
  if not exists (
    select 1 from pg_publication_tables
    where pubname = 'supabase_realtime'
      and schemaname = 'public' and tablename = 'profiles'
  ) then
    alter publication supabase_realtime add table public.profiles;
  end if;
  if not exists (
    select 1 from pg_publication_tables
    where pubname = 'supabase_realtime'
      and schemaname = 'public' and tablename = 'friend_requests'
  ) then
    alter publication supabase_realtime add table public.friend_requests;
  end if;
end $$;

-- Message actions: unsend, unsend-for-me, reply ----------------------------

create table if not exists public.message_hides (
  user_id uuid not null references public.profiles(id) on delete cascade,
  message_id uuid not null references public.messages(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (user_id, message_id)
);
alter table public.message_hides enable row level security;
drop policy if exists "hides_select_own" on public.message_hides;
create policy "hides_select_own" on public.message_hides
  for select using (auth.uid() = user_id);
drop policy if exists "hides_insert_own" on public.message_hides;
create policy "hides_insert_own" on public.message_hides
  for insert with check (auth.uid() = user_id);
drop policy if exists "hides_delete_own" on public.message_hides;
create policy "hides_delete_own" on public.message_hides
  for delete using (auth.uid() = user_id);
grant select, insert, delete on public.message_hides to authenticated;

-- Senders may unsend (delete) their own messages for everyone.
drop policy if exists "messages_delete_own" on public.messages;
create policy "messages_delete_own" on public.messages
  for delete using (auth.uid() = sender_id);
grant delete on public.messages to authenticated;

alter table public.messages
  add column if not exists reply_to uuid references public.messages(id) on delete set null;

-- Pins and stars: per user, visible only to that user ---------------------

create table if not exists public.message_pins (
  user_id uuid not null references public.profiles(id) on delete cascade,
  message_id uuid not null references public.messages(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (user_id, message_id)
);
create table if not exists public.message_stars (
  user_id uuid not null references public.profiles(id) on delete cascade,
  message_id uuid not null references public.messages(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (user_id, message_id)
);
alter table public.message_pins enable row level security;
alter table public.message_stars enable row level security;

drop policy if exists "pins_select_own" on public.message_pins;
create policy "pins_select_own" on public.message_pins
  for select using (auth.uid() = user_id);
drop policy if exists "pins_insert_own" on public.message_pins;
create policy "pins_insert_own" on public.message_pins
  for insert with check (
    auth.uid() = user_id and exists (
      select 1 from public.messages m
      where m.id = message_id and public.is_participant(m.conversation_id)
    )
  );
drop policy if exists "pins_delete_own" on public.message_pins;
create policy "pins_delete_own" on public.message_pins
  for delete using (auth.uid() = user_id);

drop policy if exists "stars_select_own" on public.message_stars;
create policy "stars_select_own" on public.message_stars
  for select using (auth.uid() = user_id);
drop policy if exists "stars_insert_own" on public.message_stars;
create policy "stars_insert_own" on public.message_stars
  for insert with check (
    auth.uid() = user_id and exists (
      select 1 from public.messages m
      where m.id = message_id and public.is_participant(m.conversation_id)
    )
  );
drop policy if exists "stars_delete_own" on public.message_stars;
create policy "stars_delete_own" on public.message_stars
  for delete using (auth.uid() = user_id);

grant select, insert, delete on public.message_pins to authenticated;
grant select, insert, delete on public.message_stars to authenticated;
