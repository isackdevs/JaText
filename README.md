# JaText

Minimal real-time texting app. Next.js (App Router) + TypeScript + Tailwind CSS
+ Supabase (Google OAuth, Postgres, Realtime). Apple Messages layout with a
Liquid Glass look.

## Setup

1. Create the database schema by running `supabase/schema.sql` in the Supabase
   SQL Editor (tables, RLS policies, triggers, realtime publication).
2. Fill `.env.local`:

   ```
   NEXT_PUBLIC_SUPABASE_URL=https://<project-ref>.supabase.co
   NEXT_PUBLIC_SUPABASE_ANON_KEY=<anon key>
   ```

3. In Supabase: Authentication > Providers > Google, add your OAuth client ID
   and secret. In Google Cloud Console, add the authorized redirect URI:
   `https://<project-ref>.supabase.co/auth/v1/callback`.
4. Add your app origin (for example `http://localhost:3000`) to
   Authentication > URL Configuration > Redirect URLs.

## Deploy (Cloudflare Pages)

The app builds as a static export, so the default settings work:

- Framework preset: `next-js-static` (or none)
- Build command: `npx next build`
- Build output directory: `out`

Environment variables (set for Production **and** Preview, they are inlined at
build time): `NEXT_PUBLIC_SUPABASE_URL`, `NEXT_PUBLIC_SUPABASE_ANON_KEY`.
Optionally set `NODE_VERSION` = `22`.

## Run

```
npm install
npm run dev
```

## Structure

```
app/
  page.tsx                  # redirects to /chats or /login
  login/page.tsx            # frosted glass sign-in card
  auth/callback/route.ts    # OAuth code exchange
  chats/page.tsx            # server-loaded conversation list
components/
  ChatApp.tsx               # layout, mobile toggle, sidebar realtime
  Sidebar.tsx               # search users, conversation rows, sign out
  ChatWindow.tsx            # messages, realtime, send, input pill
  LoginForm.tsx, Avatar.tsx
utils/supabase/
  client.ts                 # browser client
  server.ts                 # server client
  middleware.ts             # session refresh + auth redirects
supabase/schema.sql         # canonical database schema
```
