# Security Policy

Data Tracker is built so that your data cannot leave your phone: the app has **no INTERNET permission**, no accounts, no ads and no analytics.

## Reporting a vulnerability

Please report security problems privately instead of opening a public issue:

- Use GitHub's **"Report a vulnerability"** button on the repository's *Security* tab, or
- email **contact@spacecuriosity.com**.

Include what you found, how to reproduce it and the app version. I'll acknowledge reports as soon as I can.

## Scope

Things worth reporting: any way another app could read the saved usage history, backup or restore handling that could be abused (for example a crafted backup file), exported components, or any code path that could transmit data off the device.

## Secrets

No signing keys, passwords or tokens belong in this repository. Release signing details are read from a file outside the project (`../DataTracker-keys/keystore.properties`), which is never committed. If you ever find a secret in this repo, please report it.
