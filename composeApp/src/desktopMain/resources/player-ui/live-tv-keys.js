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
  let steps = 0;
  function clearTimer() {
    if (timer !== undefined) cancel(timer);
    timer = undefined;
  }
  const request = (direction, repeat = false) => {
    if (repeat) return;
    // Like MuiPlayer -> LiveTvPlaybackController.pendingProviderTune on TV,
    // keep stepping the target but defer opening the stream until it settles.
    steps += direction;
    clearTimer();
    timer = schedule(() => {
      timer = undefined;
      const offset = steps;
      steps = 0;
      if (offset !== 0) tune(offset);
    }, 200);
  };
  request.cancel = () => {
    clearTimer();
    steps = 0;
  };
  return request;
}

// The controls page loads this as a classic script; Node can test the same functions.
if (typeof module !== "undefined") module.exports = { liveChannelKeyAction, createLiveChannelKeyDebounce };
