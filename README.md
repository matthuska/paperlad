# paperlad

Scan paper straight into your [Paperless-ngx](https://docs.paperless-ngx.com/)
server from your Android phone.

paperlad uses Google's ML Kit document scanner, which finds the page edges,
straightens and cleans up the image, and handles several pages at once.
It's built to be quick whether you're working through a whole stack of paper
or filing a single receipt on the go.

*The name: paperless → paper lass → paper lad.*

## Features

- **Fast to start:** one tap from a Quick Settings tile, the launcher shortcut
  or the big Scan button.
- **Fast to repeat:** uploads run in the background, so you can scan the next
  document straight away. If the server is unreachable, they wait and retry.
- **Optional title and tags** before each upload, picked from your Paperless
  tags.
- **Share to paperlad:** send PDFs and images from other apps, one or many at
  a time.
- **Know it arrived:** paperlad tells you when Paperless has added the
  document (or rejected it, for example as a duplicate), and opens it in
  Paperless with a tap.
- **No cloud in between:** files go from your phone to your server and are
  deleted from the phone once uploaded.

Needs Android 8 or later with Google Play services (for the scanner).

## Install

paperlad isn't on the Play Store. Install it with
[Obtainium](https://github.com/ImranR98/Obtainium), which also keeps it up to
date:

1. In Obtainium, tap **Add App** and enter `https://github.com/matthuska/paperlad`.
2. Tap **Add**, then **Install**.

Or download `paperlad.apk` from the latest
[release](https://github.com/matthuska/paperlad/releases/latest).

## Set up

1. **Get an API token.** In the Paperless web UI, click your user name →
   **My Profile**, then the circular-arrow button next to **API Auth Token**.
   Copy the token. (Creating a new token replaces the old one.)
2. **Connect.** In paperlad, open **Settings**, enter your server's address
   (for example `https://paperless.example.org`) and the token, tap
   **Test connection**, then **Save**.

**Plain `http://` addresses** are only allowed for Tailscale names
(`http://paperless.<tailnet>.ts.net:8000`); use the full name, not a
`100.x.y.z` address. Over `http://`, your token and documents are protected
only by Tailscale's encryption, so that's fine when the name points straight
at the Paperless machine. Use `https://` whenever your server offers it.

## Scanning

- **Scan:** tap **Scan**, capture the pages, then tap **Upload**. Add a title
  or tags first if you like; otherwise Paperless names the document.
- **Lots of paper:** scan, upload, scan the next one. You don't have to wait
  for uploads; the list shows each document's progress.
- **One quick document:** add the tile from paperlad's Settings → **Add Quick
  Settings tile**, or long-press the app icon → **Scan**. Either opens the
  scanner directly.
- **Existing files:** share a PDF or image from any app and choose paperlad.
  Several files become separate documents.

## Building from source

See [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md).
