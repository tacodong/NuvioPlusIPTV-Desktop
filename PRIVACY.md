# Nuvio + IPTV Desktop: Google Drive backup privacy policy

Last updated: 13 December 2026

Nuvio + IPTV Desktop is a free, open-source app built from this repository. This
policy covers the optional Google Drive backup in Settings → Live TV (on desktop) or
Settings → Profiles & Sync (on Android). Nothing here applies unless you choose to
sign in to Google from the app.

## What the app accesses

When you sign in, the app asks Google for:

- **Your email address** (`openid`, `userinfo.email`), shown in the app so you can
  see which Google account holds your backup.
- **The app's own hidden folder in your Google Drive** (`drive.appdata`). The app
  can only see files it created there. It cannot see, open or change any of your
  other Drive files.

## What the app stores and where

- One backup file, `Nuvio Live TV backup.json`, in the app's hidden Drive folder. It
  holds your Live TV settings: playlists and their connection details, guides,
  favourites and similar preferences, plus a device name and a random device ID so
  backups from different devices can be told apart.
- On your own device: your Google sign-in token, your email address and backup
  bookkeeping (when it last synced). These stay on the device.

## Who receives your data

The app talks only to Google (`oauth2.googleapis.com`, `www.googleapis.com`) for
sign-in and backup. Your Google data is not sent to the app's developers or to any
other server, and it is not sold, shared, used for advertising or used to train AI
models.

## Your control

- **Sign out** in the app's backup settings. The app revokes its Google access and
  deletes the token from your device. The backup file stays in your Drive.
- **Delete the backup** at any time: in Google Drive, open Settings → Manage apps,
  find Nuvio Desktop Sync and choose "Delete hidden app data".
- **Remove access** at any time at <https://myaccount.google.com/connections>.

## Google API Services User Data Policy

The app's use of information received from Google APIs adheres to the
[Google API Services User Data Policy](https://developers.google.com/terms/api-services-user-data-policy),
including the Limited Use requirements.

## Contact

Questions: open an issue at
<https://github.com/tacodong/NuvioPlusIPTV-Desktop/issues>.
