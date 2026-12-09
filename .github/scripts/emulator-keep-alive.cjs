// Co-authored-by: Claude Code <noreply@anthropic.com>
//
// Preloaded into the Firebase emulators, with NODE_OPTIONS="--require <this file>", so that the
// Auth emulator keeps an idle connection open longer than Android keeps it for reuse (5 minutes).
// Node closes an idle connection after about 6 s: a request the app sends on it as Node closes it
// gets no answer, and the app's sign-in waits until the test gives up.
// check_emulator_keep_alive.py checks that it applies.
const http = require("node:http");

const IDLE_TIMEOUT_MS = 10 * 60 * 1000;

const listen = http.Server.prototype.listen;
http.Server.prototype.listen = function (...args) {
  this.keepAliveTimeout = IDLE_TIMEOUT_MS;
  return listen.apply(this, args);
};
