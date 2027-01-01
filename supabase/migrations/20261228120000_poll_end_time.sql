-- Polls: optional end time set at creation, "End poll now", and no votes after the end.
-- The end time lives in messages.poll as ends_at (ISO timestamp), next to question and options.

drop function if exists public.create_poll(uuid, text, text[]);

create or replace function public.create_poll(
  p_conversation uuid,
  p_question text,
  p_options text[],
  p_ends_at timestamptz default null
)
returns public.messages
language plpgsql
security definer
set search_path to 'public'
as $function$
declare
  v_q text := btrim(coalesce(p_question, ''));
  v_opts text[] := array[]::text[];
  o text;
  v_row public.messages;
  v_poll jsonb;
begin
  if auth.uid() is null then raise exception 'Not signed in'; end if;
  if not public.is_participant(p_conversation) then raise exception 'Not in this chat'; end if;
  if public.i_blocked_in(p_conversation) then raise exception 'You cannot send messages in this chat'; end if;
  if char_length(v_q) < 1 or char_length(v_q) > 200 then raise exception 'The question must be 1 to 200 characters'; end if;
  foreach o in array coalesce(p_options, array[]::text[]) loop
    o := btrim(o);
    if o = '' then continue; end if;
    if char_length(o) > 100 then raise exception 'Each option must be 100 characters or fewer'; end if;
    if lower(o) = any (select lower(x) from unnest(v_opts) x) then raise exception 'Options must be different'; end if;
    v_opts := v_opts || o;
  end loop;
  if coalesce(array_length(v_opts, 1), 0) < 2 or coalesce(array_length(v_opts, 1), 0) > 10 then
    raise exception 'A poll needs 2 to 10 options';
  end if;
  if p_ends_at is not null and p_ends_at <= now() then
    raise exception 'The end time must be in the future';
  end if;
  v_poll := jsonb_build_object('question', v_q, 'options', to_jsonb(v_opts));
  if p_ends_at is not null then
    v_poll := v_poll || jsonb_build_object('ends_at', to_char(p_ends_at at time zone 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.MS"Z"'));
  end if;
  insert into public.messages (conversation_id, sender_id, content, poll)
    values (p_conversation, auth.uid(), v_q, v_poll)
    returning * into v_row;
  return v_row;
end $function$;

-- Only the person who sent the poll can end it early. Ending sets ends_at to now.
create or replace function public.end_poll(p_message uuid)
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $function$
declare
  m public.messages;
begin
  if auth.uid() is null then raise exception 'Not signed in'; end if;
  select * into m from public.messages where id = p_message;
  if not found or m.poll is null then raise exception 'Poll not found'; end if;
  if m.sender_id <> auth.uid() then raise exception 'Only the person who made the poll can end it'; end if;
  update public.messages
    set poll = poll || jsonb_build_object('ends_at', to_char(now() at time zone 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.MS"Z"'))
    where id = p_message;
  return jsonb_build_object('ok', true);
end $function$;

create or replace function public.vote_poll(p_message uuid, p_option integer)
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $function$
declare
  m public.messages;
  n integer;
begin
  if auth.uid() is null then raise exception 'Not signed in'; end if;
  select * into m from public.messages where id = p_message;
  if not found or m.poll is null then raise exception 'Poll not found'; end if;
  if m.unsent_at is not null then raise exception 'This poll was unsent'; end if;
  if not public.is_participant(m.conversation_id) then raise exception 'Not in this chat'; end if;
  if m.poll ? 'ends_at' and (m.poll ->> 'ends_at')::timestamptz <= now() then
    raise exception 'This poll has ended';
  end if;
  n := jsonb_array_length(m.poll -> 'options');
  if p_option is null or p_option < 0 or p_option >= n then raise exception 'Invalid option'; end if;
  -- One vote per person. A second tap leaves the first vote in place.
  insert into public.poll_votes (message_id, user_id, option_index)
    values (p_message, auth.uid(), p_option)
    on conflict (message_id, user_id) do nothing;
  return jsonb_build_object('ok', true);
end $function$;
