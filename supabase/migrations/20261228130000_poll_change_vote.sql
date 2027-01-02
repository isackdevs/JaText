-- Polls: a person can change their vote until the poll ends. The latest choice counts.
-- Before this, a second vote was ignored (on conflict do nothing).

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
  -- One vote per person. Voting again replaces the earlier choice.
  insert into public.poll_votes (message_id, user_id, option_index)
    values (p_message, auth.uid(), p_option)
    on conflict (message_id, user_id) do update set option_index = excluded.option_index;
  return jsonb_build_object('ok', true);
end $function$;
