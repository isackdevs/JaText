-- Chat bubble styles.
-- profiles.bubble_style: the style this person picked (null = default blue bubble).
-- messages.bubble_style: the style copied onto each message when it is sent, so both
-- people see the style the sender had at that moment. Older messages keep their look.
alter table public.profiles add column if not exists bubble_style text;
alter table public.messages add column if not exists bubble_style text;

alter table public.profiles drop constraint if exists profiles_bubble_style_len;
alter table public.profiles add constraint profiles_bubble_style_len
  check (bubble_style is null or char_length(bubble_style) <= 32);

alter table public.messages drop constraint if exists messages_bubble_style_len;
alter table public.messages add constraint messages_bubble_style_len
  check (bubble_style is null or char_length(bubble_style) <= 32);
