#!/usr/bin/env python3
# Co-authored-by: Claude Code <noreply@anthropic.com>
"""Fails when the Auth emulator closes an idle connection that Android could still reuse.

Sends a request to the Auth emulator on port 9099, leaves the connection idle longer than Node
keeps it open by default (about 6 s), then sends a second request on it: the emulator must answer
it on the same connection, which it does only when emulator-keep-alive.cjs was preloaded into the
emulators.
"""
import http.client
import sys
import time

IDLE_SECONDS = 8  # longer than Node's default of about 6 s


def main():
    connection = http.client.HTTPConnection("127.0.0.1", 9099, timeout=10)
    connection.request("GET", "/")
    connection.getresponse().read()
    local_port = connection.sock.getsockname()[1]
    time.sleep(IDLE_SECONDS)
    try:
        connection.request("GET", "/")
        connection.getresponse().read()
        # http.client opens a new connection when it knows the old one is closed
        reused = connection.sock is not None and connection.sock.getsockname()[1] == local_port
    except (http.client.HTTPException, OSError):
        reused = False
    if not reused:
        print(
            f"The Auth emulator closed a connection left idle for {IDLE_SECONDS} s, so "
            "emulator-keep-alive.cjs didn't apply. Start the emulators with "
            "NODE_OPTIONS=\"--require <repo>/.github/scripts/emulator-keep-alive.cjs\"."
        )
        sys.exit(1)
    print(f"The Auth emulator kept a connection idle for {IDLE_SECONDS} s open.")


if __name__ == "__main__":
    main()
