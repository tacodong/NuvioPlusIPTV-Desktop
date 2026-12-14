// A signed channel step, 0 to suppress a meaningless seek, or null to leave existing keys alone.
function liveChannelKeyAction({ code, shift, blocked }, { continuousLive, liveTimeshiftActive }) {
  if (blocked || !continuousLive) return null;
  if (code === "PageUp" && !shift) return -1;
  if (code === "PageDown" && !shift) return 1;
  if (liveTimeshiftActive) return null;
  if (code === "ArrowUp" && !shift) return -1;
  if (code === "ArrowDown" && !shift) return 1;
  if (code === "ArrowLeft" || code === "ArrowRight") return 0;
  return null;
}

function createLiveChannelKeyDebounce(tune, schedule = setTimeout, cancel = clearTimeout) {
  let timer;
  function clear() {
    if (timer !== undefined) cancel(timer);
    timer = undefined;
  }
  const request = (action, repeat = false) => {
    if (repeat) return;
    // Like MuiPlayer -> LiveTvPlaybackController.pendingProviderTune on TV, let
    // the newest request replace a pending tune instead of opening each stream.
    clear();
    timer = schedule(() => {
      timer = undefined;
      tune(action);
    }, 200);
  };
  request.cancel = clear;
  return request;
}

// The controls page loads this as a classic script; Node can test the same functions.
if (typeof module !== "undefined") module.exports = { liveChannelKeyAction, createLiveChannelKeyDebounce };
