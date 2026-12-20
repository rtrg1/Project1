# Project1

## Telegram notebook setup

Before starting Jupyter, set these environment variables in the environment
that will launch the notebook kernel:

- `TELEGRAM_API_ID`: Your Telegram application's numeric API ID.
- `TELEGRAM_API_HASH`: Your Telegram application's API hash.

You can find both under **API development tools** at
[my.telegram.org](https://my.telegram.org/). Keep the values out of the
notebook and repository. If Jupyter is already running, relaunch it after
setting the variables so the kernel inherits them.
