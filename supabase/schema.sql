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
  else
    -- Opening a chat I had deleted shows it again. Old messages stay hidden for me.
    update public.conversation_participants set hidden_at = null
    where conversation_id = conv_id and user_id = me;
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

-- Moderation, reports, sanctions, inbox, and announcements -----------------

-- Moderators: the one admin account, matched on its confirmed email.
create or replace function public.is_moderator()
returns boolean
language sql
stable
security definer
set search_path = public, auth
as $$
  select exists (
    select 1 from auth.users u
    where u.id = auth.uid()
      and u.email_confirmed_at is not null
      and lower(u.email) = 'aidilzafri2013@gmail.com'
  );
$$;

create table if not exists public.message_reports (
  id uuid primary key default gen_random_uuid(),
  reporter_id uuid not null references public.profiles(id) on delete cascade,
  message_id uuid references public.messages(id) on delete set null,
  reported_user_id uuid references public.profiles(id) on delete set null,
  conversation_id uuid references public.conversations(id) on delete set null,
  -- Snapshot of the text so moderators still see it after a takedown.
  content text not null,
  status text not null default 'open' check (status in ('open', 'resolved')),
  resolution text,
  created_at timestamptz not null default now(),
  resolved_at timestamptz,
  unique (reporter_id, message_id)
);

create table if not exists public.user_sanctions (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references public.profiles(id) on delete cascade,
  kind text not null check (kind in ('timeout', 'ban')),
  expires_at timestamptz not null,
  report_id uuid references public.message_reports(id) on delete set null,
  created_by uuid references public.profiles(id) on delete set null,
  created_at timestamptz not null default now()
);

create table if not exists public.notifications (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references public.profiles(id) on delete cascade,
  title text not null,
  body text not null default '',
  created_at timestamptz not null default now()
);

create table if not exists public.announcements (
  id uuid primary key default gen_random_uuid(),
  title text not null check (char_length(title) between 1 and 120),
  body text not null default '' check (char_length(body) <= 2000),
  created_by uuid references public.profiles(id) on delete set null,
  created_at timestamptz not null default now()
);

create table if not exists public.announcement_dismissals (
  user_id uuid not null references public.profiles(id) on delete cascade,
  announcement_id uuid not null references public.announcements(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (user_id, announcement_id)
);

alter table public.message_reports enable row level security;
alter table public.user_sanctions enable row level security;
alter table public.notifications enable row level security;
alter table public.announcements enable row level security;
alter table public.announcement_dismissals enable row level security;

-- Reports: reporter sees their own; moderators see all. Writes only through RPCs.
drop policy if exists "reports_select" on public.message_reports;
create policy "reports_select" on public.message_reports
  for select using (reporter_id = auth.uid() or public.is_moderator());

-- Sanctions: the user sees their own; moderators see all. Writes only through RPCs.
drop policy if exists "sanctions_select" on public.user_sanctions;
create policy "sanctions_select" on public.user_sanctions
  for select using (user_id = auth.uid() or public.is_moderator());

-- Inbox: each user sees and deletes their own notifications.
drop policy if exists "notifications_select_own" on public.notifications;
create policy "notifications_select_own" on public.notifications
  for select using (user_id = auth.uid());
drop policy if exists "notifications_delete_own" on public.notifications;
create policy "notifications_delete_own" on public.notifications
  for delete using (user_id = auth.uid());

-- Announcements: everyone reads them. Writes only through send_announcement.
drop policy if exists "announcements_select" on public.announcements;
create policy "announcements_select" on public.announcements
  for select using (auth.uid() is not null);

-- Each user can hide an announcement from their own inbox.
drop policy if exists "dismissals_select_own" on public.announcement_dismissals;
create policy "dismissals_select_own" on public.announcement_dismissals
  for select using (user_id = auth.uid());
drop policy if exists "dismissals_insert_own" on public.announcement_dismissals;
create policy "dismissals_insert_own" on public.announcement_dismissals
  for insert with check (user_id = auth.uid());

grant select on public.message_reports, public.user_sanctions, public.announcements to authenticated;
grant select, delete on public.notifications to authenticated;
grant select, insert on public.announcement_dismissals to authenticated;

-- A timeout or a ban both stop sending. This check sits on the messages insert policy.
create or replace function public.is_sanctioned(p_user uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
  select exists (
    select 1 from public.user_sanctions s
    where s.user_id = p_user and s.expires_at > now()
  );
$$;

drop policy if exists "messages_insert" on public.messages;
create policy "messages_insert" on public.messages
  for insert with check (
    auth.uid() = sender_id
    and public.is_participant(conversation_id)
    and not public.is_sanctioned(auth.uid())
  );

-- Any participant reports another person's message. One report per reporter per message.
create or replace function public.report_message(p_message uuid)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
  v_me uuid := auth.uid();
  m public.messages%rowtype;
  v_id uuid;
begin
  if v_me is null then raise exception 'Sign in first'; end if;
  select * into m from public.messages where id = p_message;
  if not found then raise exception 'That message is no longer available'; end if;
  if not public.is_participant(m.conversation_id) then raise exception 'Not allowed'; end if;
  if m.sender_id = v_me then raise exception 'You cannot report your own message'; end if;

  insert into public.message_reports (reporter_id, message_id, reported_user_id, conversation_id, content)
  values (v_me, m.id, m.sender_id, m.conversation_id, m.content)
  on conflict (reporter_id, message_id) do nothing
  returning id into v_id;

  if v_id is not null then
    insert into public.notifications (user_id, title, body)
    values (
      v_me,
      'Thank you for reporting a message to JaText!',
      'You reported: "' || coalesce(nullif(left(m.content, 140), ''), '(unsent message)') || '". A moderator will review it and reply in your inbox.'
    );
  else
    select id into v_id from public.message_reports
    where reporter_id = v_me and message_id = m.id;
  end if;
  return v_id;
end;
$$;

-- Moderator action: take down the message and/or timeout or ban the sender.
create or replace function public.moderate_report(
  p_report uuid,
  p_takedown boolean,
  p_sanction text,
  p_amount int default null,
  p_unit text default null
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
  r public.message_reports%rowtype;
  rec record;
  v_expires timestamptz := null;
  v_summary text;
begin
  if not public.is_moderator() then raise exception 'Not allowed'; end if;
  select * into r from public.message_reports where id = p_report;
  if not found then raise exception 'Report not found'; end if;
  if r.status <> 'open' then raise exception 'This report is already resolved'; end if;
  -- A person report has no message to take down; only the sanction applies.
  if r.kind = 'user' then p_takedown := false; end if;
  if p_sanction not in ('none', 'timeout', 'ban') then raise exception 'Unknown action'; end if;

  if p_sanction <> 'none' then
    if p_amount is null or p_amount < 1 or p_amount > 1000 then
      raise exception 'Duration must be between 1 and 1000';
    end if;
    v_expires := case p_unit
      when 'minutes' then now() + make_interval(mins => p_amount)
      when 'hours'   then now() + make_interval(hours => p_amount)
      when 'days'    then now() + make_interval(days => p_amount)
      when 'months'  then now() + make_interval(months => p_amount)
      when 'years'   then now() + make_interval(years => p_amount)
      else null
    end;
    if v_expires is null then raise exception 'Unknown duration unit'; end if;
  end if;

  v_summary := concat_ws(
    ', ',
    case when p_takedown then 'message taken down' end,
    case when p_sanction <> 'none' then p_sanction || ' ' || p_amount || ' ' || p_unit end
  );
  if v_summary is null or v_summary = '' then v_summary := 'no action'; end if;

  -- Resolve this report. A takedown also resolves every open report on the same message.
  for rec in
    select mr.id, mr.reporter_id from public.message_reports mr
    where mr.status = 'open'
      and (mr.id = p_report or (p_takedown and r.message_id is not null and mr.message_id = r.message_id))
  loop
    update public.message_reports
    set status = 'resolved', resolved_at = now(), resolution = v_summary
    where id = rec.id;

    insert into public.notifications (user_id, title, body)
    values (
      rec.reporter_id,
      case when p_takedown
        then 'We have taken action and successfully taken down the message. Thanks for making JaText safe!'
        else 'We have reviewed your report and taken action. Thanks for making JaText safe!'
      end,
      'Action on the message you reported: ' || v_summary || '.'
    );
  end loop;

  if p_takedown and r.message_id is not null then
    delete from public.messages where id = r.message_id;
  end if;

  if p_sanction <> 'none' and r.reported_user_id is not null then
    insert into public.user_sanctions (user_id, kind, expires_at, report_id, created_by)
    values (r.reported_user_id, p_sanction, v_expires, p_report, auth.uid());
  end if;
end;
$$;

-- Moderator: public announcement, shown in every user's inbox.
create or replace function public.send_announcement(p_title text, p_body text)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare v_id uuid;
begin
  if not public.is_moderator() then raise exception 'Not allowed'; end if;
  if p_title is null or char_length(trim(p_title)) = 0 then raise exception 'Title is required'; end if;
  insert into public.announcements (title, body, created_by)
  values (trim(p_title), coalesce(trim(p_body), ''), auth.uid())
  returning id into v_id;
  return v_id;
end;
$$;

-- Only signed-in users may call these. Nobody else gets execute.
revoke all on function public.is_moderator() from public, anon;
revoke all on function public.is_sanctioned(uuid) from public, anon;
revoke all on function public.report_message(uuid) from public, anon;
revoke all on function public.moderate_report(uuid, boolean, text, int, text) from public, anon;
revoke all on function public.send_announcement(text, text) from public, anon;
grant execute on function public.is_moderator() to authenticated;
grant execute on function public.is_sanctioned(uuid) to authenticated;
grant execute on function public.report_message(uuid) to authenticated;
grant execute on function public.moderate_report(uuid, boolean, text, int, text) to authenticated;
grant execute on function public.send_announcement(text, text) to authenticated;

-- Unsend for everyone (instant, with undo), forwarded label ---------------
-- An unsent message keeps its row but loses its content; the sender's client
-- holds the text for the undo window. Undo restores it within 60 seconds.
alter table public.messages add column if not exists unsent_at timestamptz;
alter table public.messages add column if not exists is_forwarded boolean not null default false;

create or replace function public.unsend_message(p_message uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
  v_me uuid := auth.uid();
begin
  if v_me is null then raise exception 'Sign in first'; end if;
  update public.messages
     set content = '', unsent_at = now()
   where id = p_message and sender_id = v_me and unsent_at is null;
  if not found then raise exception 'That message is no longer available'; end if;
end;
$$;

create or replace function public.restore_message(p_message uuid, p_content text)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
  v_me uuid := auth.uid();
begin
  if v_me is null then raise exception 'Sign in first'; end if;
  if p_content is null or length(p_content) = 0 then raise exception 'Nothing to restore'; end if;
  update public.messages
     set content = p_content, unsent_at = null
   where id = p_message and sender_id = v_me
     and unsent_at is not null and unsent_at > now() - interval '60 seconds';
  if not found then raise exception 'Undo is no longer available'; end if;
end;
$$;

revoke all on function public.unsend_message(uuid) from public, anon;
revoke all on function public.restore_message(uuid, text) from public, anon;
grant execute on function public.unsend_message(uuid) to authenticated;
grant execute on function public.restore_message(uuid, text) to authenticated;

-- Inbox: read state, unread badge, and realtime ---------------------------
alter table public.notifications add column if not exists read_at timestamptz;

-- Backfill: older notices were written with an empty body, so they expanded to nothing.
update public.notifications
set body = 'You reported a message. A moderator will review it and reply in your inbox.'
where body = '' and title = 'Thank you for reporting a message to JaText!';

update public.notifications
set body = 'Thanks for making JaText safe. Your report was reviewed.'
where body = '' and title like 'We have %';

create table if not exists public.announcement_reads (
  user_id uuid not null references public.profiles(id) on delete cascade,
  announcement_id uuid not null references public.announcements(id) on delete cascade,
  read_at timestamptz not null default now(),
  primary key (user_id, announcement_id)
);

alter table public.announcement_reads enable row level security;

drop policy if exists "reads_select_own" on public.announcement_reads;
create policy "reads_select_own" on public.announcement_reads
  for select using (user_id = auth.uid());

grant select on public.announcement_reads to authenticated;

-- Opening an inbox item marks it read. Only my own rows can change.
create or replace function public.mark_inbox_read(p_kind text, p_id uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare v_me uuid := auth.uid();
begin
  if v_me is null then raise exception 'Sign in first'; end if;
  if p_kind = 'notice' then
    update public.notifications set read_at = now()
    where id = p_id and user_id = v_me and read_at is null;
  elsif p_kind = 'announcement' then
    insert into public.announcement_reads (user_id, announcement_id)
    values (v_me, p_id)
    on conflict do nothing;
  else
    raise exception 'Unknown inbox item';
  end if;
end;
$$;

-- Unread notices, plus announcements I have neither read nor deleted.
create or replace function public.inbox_unread_count()
returns integer
language sql
stable
security definer
set search_path = public
as $$
  select
    (select count(*)::int from public.notifications n
      where n.user_id = auth.uid() and n.read_at is null)
    +
    (select count(*)::int from public.announcements a
      where not exists (
              select 1 from public.announcement_dismissals d
              where d.user_id = auth.uid() and d.announcement_id = a.id)
        and not exists (
              select 1 from public.announcement_reads r
              where r.user_id = auth.uid() and r.announcement_id = a.id));
$$;

revoke all on function public.mark_inbox_read(text, uuid) from public, anon;
revoke all on function public.inbox_unread_count() from public, anon;
grant execute on function public.mark_inbox_read(text, uuid) to authenticated;
grant execute on function public.inbox_unread_count() to authenticated;

-- Live inbox: new notices and announcements push to open clients.
do $$
begin
  if not exists (
    select 1 from pg_publication_tables
    where pubname = 'supabase_realtime'
      and schemaname = 'public' and tablename = 'notifications'
  ) then
    alter publication supabase_realtime add table public.notifications;
  end if;
  if not exists (
    select 1 from pg_publication_tables
    where pubname = 'supabase_realtime'
      and schemaname = 'public' and tablename = 'announcements'
  ) then
    alter publication supabase_realtime add table public.announcements;
  end if;
end $$;

-- Chat actions: block, report a user, clear and delete chat ----------------

-- Blocks. The blocker stops seeing the blocked person's messages and cannot send
-- in shared chats. The blocked person is not told and can keep chatting.
create table if not exists public.user_blocks (
  blocker_id uuid not null references public.profiles(id) on delete cascade,
  blocked_id uuid not null references public.profiles(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (blocker_id, blocked_id),
  check (blocker_id <> blocked_id)
);
alter table public.user_blocks enable row level security;
drop policy if exists "blocks_select_own" on public.user_blocks;
create policy "blocks_select_own" on public.user_blocks
  for select using (auth.uid() = blocker_id);
grant select on public.user_blocks to authenticated;

-- Did I block this person? Did I block anyone in this chat?
create or replace function public.i_blocked(p_user uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
  select exists (
    select 1 from public.user_blocks b
    where b.blocker_id = auth.uid() and b.blocked_id = p_user
  );
$$;

create or replace function public.i_blocked_in(p_conv uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
  select exists (
    select 1 from public.user_blocks b
    join public.conversation_participants cp on cp.user_id = b.blocked_id
    where b.blocker_id = auth.uid() and cp.conversation_id = p_conv
  );
$$;

-- I do not see messages from someone I blocked, and I cannot send in that chat.
drop policy if exists "messages_select" on public.messages;
create policy "messages_select" on public.messages
  for select using (
    public.is_participant(conversation_id) and not public.i_blocked(sender_id)
  );
drop policy if exists "messages_insert" on public.messages;
create policy "messages_insert" on public.messages
  for insert with check (
    auth.uid() = sender_id
    and public.is_participant(conversation_id)
    and not public.i_blocked_in(conversation_id)
  );

create or replace function public.block_user(p_user uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare v_me uuid := auth.uid();
begin
  if v_me is null then raise exception 'Sign in first'; end if;
  if p_user is null or p_user = v_me then raise exception 'You cannot block yourself'; end if;
  insert into public.user_blocks (blocker_id, blocked_id) values (v_me, p_user)
  on conflict do nothing;
end;
$$;

create or replace function public.unblock_user(p_user uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare v_me uuid := auth.uid();
begin
  if v_me is null then raise exception 'Sign in first'; end if;
  delete from public.user_blocks where blocker_id = v_me and blocked_id = p_user;
end;
$$;

-- Report a person (not a message). Needs a reason of at least 10 words and an
-- optional image. One open user report per reporter per person.
alter table public.message_reports
  add column if not exists kind text not null default 'message';
alter table public.message_reports drop constraint if exists message_reports_kind_check;
alter table public.message_reports
  add constraint message_reports_kind_check check (kind in ('message', 'user'));
alter table public.message_reports add column if not exists reason text;
alter table public.message_reports add column if not exists attachment_url text;
create unique index if not exists message_reports_open_user_key
  on public.message_reports (reporter_id, reported_user_id)
  where kind = 'user' and status = 'open';

create or replace function public.report_user(
  p_user uuid,
  p_reason text,
  p_attachment text default null
)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
  v_me uuid := auth.uid();
  v_reason text := trim(coalesce(p_reason, ''));
  v_conv uuid;
  v_words int;
  v_id uuid;
  v_name text;
begin
  if v_me is null then raise exception 'Sign in first'; end if;
  if p_user is null or p_user = v_me then raise exception 'You cannot report yourself'; end if;
  select cp.conversation_id into v_conv
  from public.conversation_participants cp
  join public.conversation_participants cp2
    on cp2.conversation_id = cp.conversation_id
  where cp.user_id = v_me and cp2.user_id = p_user
  limit 1;
  if v_conv is null then raise exception 'You can only report people you chat with'; end if;
  if char_length(v_reason) > 4000 then raise exception 'Keep the reason under 4000 characters'; end if;
  v_words := coalesce(array_length(regexp_split_to_array(v_reason, '\s+'), 1), 0);
  if v_words < 10 then raise exception 'Write at least 10 words about why you are reporting this person'; end if;
  if v_words > 200 then raise exception 'Keep the reason to 200 words or fewer'; end if;

  begin
    insert into public.message_reports
      (reporter_id, message_id, reported_user_id, conversation_id, content, kind, reason, attachment_url)
    values
      (v_me, null, p_user, v_conv, v_reason, 'user', v_reason, nullif(p_attachment, ''))
    returning id into v_id;
  exception when unique_violation then
    raise exception 'You already have an open report for this person';
  end;

  select coalesce(nullif(trim(full_name), ''), username, split_part(email, '@', 1), 'this user')
    into v_name from public.profiles where id = p_user;
  insert into public.notifications (user_id, title, body)
  values (
    v_me,
    'Thank you for reporting a user to JaText!',
    'You reported ' || v_name || '. A moderator will review your report and reply in your inbox.'
  );
  return v_id;
end;
$$;

-- Clear chat: every message in the chat is removed; the chat itself stays.
-- Delete chat: the chat and all its messages are removed.
-- Delete chat (for me only) hides the chat on my side. A new message brings it back.
alter table public.conversation_participants add column if not exists hidden_at timestamptz;

-- Clear chat (for me only): hide every message in the chat for my side. The other person keeps theirs.
create or replace function public.clear_conversation(p_conv uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
  if not public.is_participant(p_conv) then raise exception 'Not allowed'; end if;
  insert into public.message_hides (user_id, message_id)
  select auth.uid(), m.id
  from public.messages m
  where m.conversation_id = p_conv
  on conflict (user_id, message_id) do nothing;
end;
$$;

-- Delete chat (for me only): I leave the chat. The other person keeps it. If nobody is left, the chat goes.
create or replace function public.delete_conversation(p_conv uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
  if not public.is_participant(p_conv) then raise exception 'Not allowed'; end if;
  -- Hide what is there now for me, and drop the chat from my list.
  insert into public.message_hides (user_id, message_id)
  select auth.uid(), m.id from public.messages m
  where m.conversation_id = p_conv
  on conflict (user_id, message_id) do nothing;
  update public.conversation_participants set hidden_at = now()
  where conversation_id = p_conv and user_id = auth.uid();
  -- Nobody still has it: remove the chat and its messages.
  if not exists (
    select 1 from public.conversation_participants
    where conversation_id = p_conv and hidden_at is null
  ) then
    delete from public.conversations where id = p_conv;
  end if;
end;
$$;

-- A new message brings a hidden chat back for everyone who hid it. Their old messages stay hidden.
create or replace function public.unhide_on_new_message()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  update public.conversation_participants set hidden_at = null
  where conversation_id = new.conversation_id and hidden_at is not null;
  return new;
end;
$$;

drop trigger if exists messages_unhide_chats on public.messages;
create trigger messages_unhide_chats
  after insert on public.messages
  for each row execute function public.unhide_on_new_message();

revoke all on function public.i_blocked(uuid) from public, anon;
revoke all on function public.i_blocked_in(uuid) from public, anon;
revoke all on function public.block_user(uuid) from public, anon;
revoke all on function public.unblock_user(uuid) from public, anon;
revoke all on function public.report_user(uuid, text, text) from public, anon;
revoke all on function public.clear_conversation(uuid) from public, anon;
revoke all on function public.delete_conversation(uuid) from public, anon;
grant execute on function public.i_blocked(uuid) to authenticated;
grant execute on function public.i_blocked_in(uuid) to authenticated;
grant execute on function public.block_user(uuid) to authenticated;
grant execute on function public.unblock_user(uuid) to authenticated;
grant execute on function public.report_user(uuid, text, text) to authenticated;
grant execute on function public.clear_conversation(uuid) to authenticated;
grant execute on function public.delete_conversation(uuid) to authenticated;

-- Report photos: public bucket with unguessable paths, upload only into my folder.
insert into storage.buckets (id, name, public)
values ('report-attachments', 'report-attachments', true)
on conflict (id) do nothing;
drop policy if exists "report_attachments_read" on storage.objects;
create policy "report_attachments_read" on storage.objects
  for select using (bucket_id = 'report-attachments');
drop policy if exists "report_attachments_write" on storage.objects;
create policy "report_attachments_write" on storage.objects
  for insert with check (
    bucket_id = 'report-attachments'
    and (storage.foldername(name))[1] = auth.uid()::text
  );

-- Live: chat list changes (a chat's row) are published for the sidebar.
do $$
begin
  if not exists (
    select 1 from pg_publication_tables
    where pubname = 'supabase_realtime'
      and schemaname = 'public' and tablename = 'conversations'
  ) then
    alter publication supabase_realtime add table public.conversations;
  end if;
end $$;

-- Chat themes: one theme per chat, shown the same on both sides.
-- Album images go to the public chat-themes bucket, in the uploader's own folder.
alter table public.conversations
  add column if not exists theme_key text not null default 'default',
  add column if not exists theme_url text;

alter table public.conversations drop constraint if exists conversations_theme_key_check;
alter table public.conversations add constraint conversations_theme_key_check
  check (theme_key in ('default', 'meadow', 'space', 'cat_collage', 'raining_cats', 'cotton_candy', 'custom'));

insert into storage.buckets (id, name, public)
values ('chat-themes', 'chat-themes', true)
on conflict (id) do nothing;

drop policy if exists "chat_themes_read" on storage.objects;
create policy "chat_themes_read" on storage.objects
  for select using (bucket_id = 'chat-themes');
drop policy if exists "chat_themes_write" on storage.objects;
create policy "chat_themes_write" on storage.objects
  for insert with check (
    bucket_id = 'chat-themes'
    and (storage.foldername(name))[1] = auth.uid()::text
  );

create or replace function public.set_chat_theme(p_conv uuid, p_key text, p_url text default null)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
  if auth.uid() is null then raise exception 'Sign in first'; end if;
  if not public.is_participant(p_conv) then raise exception 'Not allowed'; end if;
  if p_key not in ('default', 'meadow', 'space', 'cat_collage', 'raining_cats', 'cotton_candy', 'custom') then
    raise exception 'Unknown chat theme';
  end if;
  if p_key = 'custom' then
    -- Only an image I uploaded myself can be my album theme.
    if p_url is null or position('/storage/v1/object/public/chat-themes/' || auth.uid()::text || '/' in p_url) = 0 then
      raise exception 'Pick an image from your album';
    end if;
    update public.conversations set theme_key = 'custom', theme_url = p_url where id = p_conv;
  else
    update public.conversations set theme_key = p_key, theme_url = null where id = p_conv;
  end if;
end;
$$;

revoke all on function public.set_chat_theme(uuid, text, text) from public, anon;
grant execute on function public.set_chat_theme(uuid, text, text) to authenticated;

-- Message status: delivered and read ---------------------------------------
-- Each participant records how far they have received and read a chat, as
-- timestamps. Sender-side ticks compare a message's created_at with the
-- other person's marks: read >= created_at means "Read", delivered >=
-- created_at means "Delivered", otherwise no status.
alter table public.conversation_participants add column if not exists last_delivered_at timestamptz;
alter table public.conversation_participants add column if not exists last_read_at timestamptz;

create or replace function public.mark_delivered(p_conv uuid default null)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
  if auth.uid() is null then raise exception 'Sign in first'; end if;
  -- Null means "everything I have loaded": used on app start.
  update public.conversation_participants
     set last_delivered_at = greatest(coalesce(last_delivered_at, '-infinity'::timestamptz), now())
   where user_id = auth.uid()
     and (p_conv is null or conversation_id = p_conv);
end;
$$;

create or replace function public.mark_read(p_conv uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
  if auth.uid() is null then raise exception 'Sign in first'; end if;
  -- Reading implies delivered.
  update public.conversation_participants
     set last_read_at = greatest(coalesce(last_read_at, '-infinity'::timestamptz), now()),
         last_delivered_at = greatest(coalesce(last_delivered_at, '-infinity'::timestamptz), now())
   where conversation_id = p_conv and user_id = auth.uid();
end;
$$;

revoke all on function public.mark_delivered(uuid) from public, anon;
grant execute on function public.mark_delivered(uuid) to authenticated;
revoke all on function public.mark_read(uuid) from public, anon;
grant execute on function public.mark_read(uuid) to authenticated;

do $$
begin
  if not exists (
    select 1 from pg_publication_tables
    where pubname = 'supabase_realtime' and tablename = 'conversation_participants'
  ) then
    alter publication supabase_realtime add table public.conversation_participants;
  end if;
end $$;

-- Push notifications -------------------------------------------------------
-- One row per device endpoint: a Web Push subscription (web) or an FCM token
-- (android). Rows are written only through the RPCs below, so a device can
-- only register for the signed-in user. The notify edge function reads them
-- with the service role.
create table if not exists public.push_subscriptions (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references public.profiles(id) on delete cascade,
  platform text not null check (platform in ('web', 'android')),
  endpoint text not null unique,
  p256dh text,
  auth text,
  created_at timestamptz not null default now()
);

create index if not exists push_subscriptions_user_idx on public.push_subscriptions (user_id);

alter table public.push_subscriptions enable row level security;

drop policy if exists "push_select_own" on public.push_subscriptions;
create policy "push_select_own" on public.push_subscriptions
  for select using (auth.uid() = user_id);

drop policy if exists "push_delete_own" on public.push_subscriptions;
create policy "push_delete_own" on public.push_subscriptions
  for delete using (auth.uid() = user_id);

create or replace function public.register_push_endpoint(
  p_platform text,
  p_endpoint text,
  p_p256dh text default null,
  p_auth text default null
)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
  if auth.uid() is null then raise exception 'Sign in first'; end if;
  if p_platform not in ('web', 'android') then raise exception 'Unknown platform'; end if;
  if p_endpoint is null or length(p_endpoint) = 0 or length(p_endpoint) > 4096 then
    raise exception 'Bad endpoint';
  end if;
  -- A device can change hands between accounts: the newest sign-in owns it.
  delete from public.push_subscriptions where endpoint = p_endpoint;
  insert into public.push_subscriptions (user_id, platform, endpoint, p256dh, auth)
  values (auth.uid(), p_platform, p_endpoint, p_p256dh, p_auth);
end;
$$;

create or replace function public.unregister_push_endpoint(p_endpoint text)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
  if auth.uid() is null then raise exception 'Sign in first'; end if;
  delete from public.push_subscriptions
  where endpoint = p_endpoint and user_id = auth.uid();
end;
$$;

revoke all on function public.register_push_endpoint(text, text, text, text) from public, anon;
grant execute on function public.register_push_endpoint(text, text, text, text) to authenticated;
revoke all on function public.unregister_push_endpoint(text) from public, anon;
grant execute on function public.unregister_push_endpoint(text) to authenticated;

-- Scheduled messages --------------------------------------------------------
-- A message the sender queues for a future time. pg_cron posts it into the chat
-- every minute, so it sends even when every browser and phone is closed.
-- Applied as migration "scheduled_messages".
create extension if not exists pg_cron with schema pg_catalog;

create table if not exists public.scheduled_messages (
  id uuid primary key default gen_random_uuid(),
  conversation_id uuid not null references public.conversations(id) on delete cascade,
  sender_id uuid not null references auth.users(id) on delete cascade,
  content text not null check (char_length(btrim(content)) between 1 and 4000),
  send_at timestamptz not null,
  status text not null default 'pending' check (status in ('pending', 'sent', 'cancelled')),
  message_id uuid references public.messages(id) on delete set null,
  created_at timestamptz not null default now()
);

create index if not exists scheduled_messages_due_idx on public.scheduled_messages (send_at) where status = 'pending';
create index if not exists scheduled_messages_conv_idx on public.scheduled_messages (conversation_id, sender_id) where status = 'pending';

alter table public.scheduled_messages enable row level security;
drop policy if exists scheduled_select_own on public.scheduled_messages;
create policy scheduled_select_own on public.scheduled_messages for select using (auth.uid() = sender_id);

create or replace function public.schedule_message(p_conv uuid, p_content text, p_send_at timestamptz)
returns uuid language plpgsql security definer set search_path = public as $$
declare
  me uuid := auth.uid();
  clean text := btrim(coalesce(p_content, ''));
  new_id uuid;
begin
  if me is null then raise exception 'Sign in first.'; end if;
  if not is_participant(p_conv) then raise exception 'You are not in this chat.'; end if;
  if i_blocked_in(p_conv) then raise exception 'You cannot message this person.'; end if;
  if char_length(clean) < 1 or char_length(clean) > 4000 then raise exception 'Message must be 1 to 4000 characters.'; end if;
  if p_send_at < now() + interval '1 minute' then raise exception 'Pick a time at least a minute from now.'; end if;
  if p_send_at > now() + interval '365 days' then raise exception 'Pick a time within a year.'; end if;
  insert into public.scheduled_messages (conversation_id, sender_id, content, send_at)
  values (p_conv, me, clean, p_send_at) returning id into new_id;
  return new_id;
end $$;

create or replace function public.cancel_scheduled_message(p_id uuid)
returns void language plpgsql security definer set search_path = public as $$
begin
  update public.scheduled_messages set status = 'cancelled'
  where id = p_id and sender_id = auth.uid() and status = 'pending';
  if not found then raise exception 'That scheduled message was already sent or cancelled.'; end if;
end $$;

-- Posts every due message. A message is cancelled, not sent, when the sender has left
-- the chat or a block exists between the sender and anyone else in it.
create or replace function public.deliver_scheduled_messages()
returns integer language plpgsql security definer set search_path = public as $$
declare
  r record;
  new_msg uuid;
  delivered integer := 0;
begin
  for r in
    select * from public.scheduled_messages
    where status = 'pending' and send_at <= now()
    order by send_at
    for update skip locked
  loop
    if not exists (
         select 1 from public.conversation_participants p
         where p.conversation_id = r.conversation_id and p.user_id = r.sender_id
       )
       or exists (
         select 1 from public.conversation_participants p
         join public.user_blocks b
           on (b.blocker_id = r.sender_id and b.blocked_id = p.user_id)
           or (b.blocker_id = p.user_id and b.blocked_id = r.sender_id)
         where p.conversation_id = r.conversation_id and p.user_id <> r.sender_id
       ) then
      update public.scheduled_messages set status = 'cancelled' where id = r.id;
    else
      insert into public.messages (conversation_id, sender_id, content)
      values (r.conversation_id, r.sender_id, r.content)
      returning id into new_msg;
      update public.scheduled_messages set status = 'sent', message_id = new_msg where id = r.id;
      delivered := delivered + 1;
    end if;
  end loop;
  return delivered;
end $$;

revoke all on function public.deliver_scheduled_messages() from public, anon, authenticated;
revoke all on function public.schedule_message(uuid, text, timestamptz) from public, anon;
grant execute on function public.schedule_message(uuid, text, timestamptz) to authenticated;
revoke all on function public.cancel_scheduled_message(uuid) from public, anon;
grant execute on function public.cancel_scheduled_message(uuid) to authenticated;

do $$
begin
  if exists (select 1 from cron.job where jobname = 'deliver-scheduled-messages') then
    perform cron.unschedule('deliver-scheduled-messages');
  end if;
end $$;
select cron.schedule('deliver-scheduled-messages', '* * * * *', 'select public.deliver_scheduled_messages()');

-- Scheduled messages: push on delivery ------------------------------------
-- deliver_scheduled_messages() posts the message through pg_net to notify, with the
-- scheduler secret (held in vault as cron_notify_secret). notify asks
-- check_cron_secret, which only service_role may call. Applied as migration
-- scheduled_messages_push.
create extension if not exists pg_net with schema extensions;

create or replace function public.check_cron_secret(p text)
returns boolean language sql stable security definer set search_path = public, vault as $$
  select exists (select 1 from vault.decrypted_secrets where name = 'cron_notify_secret' and decrypted_secret = p);
$$;
revoke all on function public.check_cron_secret(text) from public, anon, authenticated;
grant execute on function public.check_cron_secret(text) to service_role;
