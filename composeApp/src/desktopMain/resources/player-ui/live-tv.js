// Android TV Modern play bar and panels, adapted for the desktop player's web layer.
const ModernLiveTv = (() => {
  const icons = {
    play: "M8 5v14l11-7z", pause: "M6 5h4v14H6zm8 0h4v14h-4z", goLive: "M3 5h18v14H3zm6 3v8l7-4z",
    startOver: "M12 5V2L7 7l5 5V8a6 6 0 1 1-6 6H3a9 9 0 1 0 9-9z",
    seekBack: "M12 5V2L7 7l5 5V8a6 6 0 1 1-6 6H3a9 9 0 1 0 9-9z",
    seekForward: "M12 5V2l5 5-5 5V8a6 6 0 1 0 6 6h3a9 9 0 1 1-9-9z",
    record: "M12 4a8 8 0 1 0 0 16 8 8 0 1 0 0-16z",
    subtitles: "M3 5h18v14H3zm3 4v6h5v-2H8v-2h3V9zm7 0v6h5v-2h-3v-2h3V9z",
    audio: "M12 2a9 9 0 0 0-9 9v8h6v-8H5a7 7 0 0 1 14 0h-4v8h6v-8a9 9 0 0 0-9-9z",
    backups: "M7 6v3h8V6l5 4-5 4v-3H7zm10 7v2H9v-3l-5 4 5 4v-3h8z",
    favorite: "m12 2 3.1 6.3 6.9 1-5 4.9 1.2 6.8-6.2-3.2-6.2 3.2L7 14.2 2 9.3l6.9-1z",
    multiview: "M3 3h8v8H3zm10 0h8v8h-8zM3 13h8v8H3zm10 0h8v8h-8z",
    channels: "M3 6h18v13H3zm2 2v9h14V8zm3-6 4 3 4-3 1 1-5 4-5-4z",
    guide: "m12 3 10 6-10 6L2 9zm-9 9 9 5 9-5 1 2-10 6-10-6z",
    remind: "M12 2c-1 0-2 1-2 2-3 1-4 3-4 7v4l-2 2v2h16v-2l-2-2v-4c0-4-1-6-4-7 0-1-1-2-2-2zm-2 18h4a2 2 0 0 1-4 0z",
    recent: "M12 3a9 9 0 0 0-8 4H2v6h6V7H6a7 7 0 1 1 0 10l-2 1a9 9 0 1 0 8-15zm-1 4h2v5l4 3-1 2-5-4z",
    previousChannel: "M9 5 2 12l7 7v-5h5a5 5 0 0 0 5-5V7h-2v2a3 3 0 0 1-3 3H9zm11 8v7h2v-7z",
    more: "M5 10a2 2 0 1 0 0 4 2 2 0 0 0 0-4zm7 0a2 2 0 1 0 0 4 2 2 0 0 0 0-4zm7 0a2 2 0 1 0 0 4 2 2 0 0 0 0-4z",
    close: "m5 4 7 7 7-7 1 1-7 7 7 7-1 1-7-7-7 7-1-1 7-7-7-7z",
    details: "M12 2a10 10 0 1 0 0 20 10 10 0 1 0 0-20zm-1 5h2v2h-2zm0 4h2v6h-2z",
    sleep: "M12 2a10 10 0 1 0 10 12A9 9 0 0 1 12 2z", reload: "M17 3v3a8 8 0 1 0 3 7h-2a6 6 0 1 1-2-5h-4v2h8V3z",
    hide: "m3 2 19 19-1 1-4-4c-6 3-12-1-15-6a15 15 0 0 1 4-5L2 3zm10 5c4 0 7 2 9 5a16 16 0 0 1-2 3z",
    sync: "M4 9h2v6H4zm4-5h2v16H8zm4 3h2v10h-2zm4-4h2v18h-2zm4 6h2v6h-2z",
  };
  const order = ["channels", "favorite", "audio", "guide", "seekBack", "play", "seekForward", "goLive", "startOver", "backups", "remind", "record", "subtitles", "multiview", "recent", "more"];
  icons.recordUntil = icons.record;
  function safeImageUrl(value) {
    if (typeof value !== "string" || !/^https?:\/\//i.test(value)) return "";
    try { const u = new URL(value); return u.hostname && !u.username && !u.password ? u.href : ""; }
    catch { return ""; }
  }
  function encodeEdit(value) {
    return Array.from(new TextEncoder().encode(value), b => b.toString(16).padStart(2, "0")).join("");
  }
  function create(root, api) {
    const doc = root.ownerDocument;
    const el = (tag, cls, value) => {
      const element = doc.createElement(tag);
      if (cls) element.className = cls;
      if (value != null) element.textContent = value;
      return element;
    };
    const surface = el("section", "modern-live-tv");
    const bar = el("div", "modern-live-bar");
    const panel = el("div", "modern-live-panel");
    const score = el("aside", "modern-live-score");
    const goal = el("aside", "modern-live-goal");
    goal.setAttribute("role", "status");
    panel.setAttribute("role", "dialog");
    panel.setAttribute("aria-modal", "true");
    surface.append(bar, panel, score, goal);
    root.append(surface);
    const originalSeek = api.seek.parentNode, originalVolume = api.volumeControl.parentNode;
    const seekAnchor = api.seek.nextSibling, volumeAnchor = api.volumeControl.nextSibling;
    let overflowActions = [];
    let data, view = "", detail, subMenu, lastStateKey, lastPlaying, lastGoal, lastSeekable, goalWakeTimer;
    const label = key => data?.labels?.[key] || "";
    const post = (verb, value = 0) => api.send(`liveTv:${verb}`, value);
    const bind = (text, click, cls, icon) => {
      const b = el("button", cls, icon ? null : text);
      if (icon) {
        const ns = "http://www.w3.org/2000/svg";
        const svg = doc.createElementNS(ns, "svg");
        svg.setAttribute("viewBox", "0 0 24 24"); svg.setAttribute("aria-hidden", "true");
        if (icon.startsWith("#")) {
          const use = doc.createElementNS(ns, "use"); use.setAttribute("href", icon); svg.append(use);
        } else {
          const path = doc.createElementNS(ns, "path"); path.setAttribute("d", icon); path.setAttribute("fill-rule", "evenodd"); svg.append(path);
        }
        b.append(svg);
      }
      b.type = "button";
      if (icon) {
        b.setAttribute("aria-label", text);
        b.append(el("span", cls.includes("menu-item") ? "modern-live-menu-label" : "modern-live-tooltip", text));
      }
      b.addEventListener("click", e => { e.stopPropagation(); click(); });
      return b;
    };
    function image(row) {
      const box = el("span", "modern-live-logo", row.number > 0 ? row.number : "");
      const src = safeImageUrl(row.logo);
      if (src) {
        const img = el("img");
        img.alt = "";
        img.referrerPolicy = "no-referrer";
        img.addEventListener("error", () => img.remove(), { once: true });
        img.src = src;
        box.append(img);
      }
      return box;
    }
    function focusFirst() { panel.querySelector("button")?.focus({ preventScroll: true }); }
    function open(name) {
      view = name;
      detail = null; subMenu = null;
      post(name);
      drawPanel();
      focusFirst();
      api.refresh();
    }
    function close() {
      if (!view) return false;
      if (subMenu) { subMenu = subMenu === "newGroup" ? "groups" : null; drawPanel(); focusFirst(); return true; }
      if (view === "options") { open("more"); return true; }
      if (detail) {
        const token = detail.token;
        detail = null;
        drawPanel();
        (panel.querySelector(`[data-row-token="${token}"]`) || panel.querySelector("button"))?.focus();
        return true;
      }
      const previous = view;
      view = "";
      post("close");
      api.refresh();
      const b = bar.querySelector(`[data-modern-action="${previous}"]`);
      if (b) b.focus({ preventScroll: true }); else api.focusRoot();
      return true;
    }
    function tune(row) {
      if (!row.token) return;
      post("tune", row.token);
      if (!data.keepOpen && view) {
        view = "";
        detail = null;
        api.focusRoot();
        api.refresh();
      }
    }
    function runAction(action) {
      if (action === "play") api.play();
      else if (action === "seekBack" || action === "seekForward") api.step(action === "seekForward");
      else if (action === "previousChannel") api.previousChannel();
      else if (action === "audio" || action === "subtitles") api.existing(action);
      else if (["channels", "backups", "more", "guide", "recent"].includes(action)) open(action);
      else post(action);
    }
    function fitActions() {
      const row = bar.querySelector(".modern-live-action-row");
      if (!row || !row.clientWidth) return;
      const actions = row.querySelector(".modern-live-actions");
      const buttons = Array.from(actions.querySelectorAll("button"));
      const oldOverflow = overflowActions.join();
      const focused = doc.activeElement;
      for (const button of buttons) button.hidden = false;
      row.classList.remove("modern-live-volume-compact");
      const gap = parseFloat(getComputedStyle(actions).columnGap) || 0;
      const needed = buttons.reduce((sum, b) => sum + b.offsetWidth, 6) + Math.max(0, buttons.length - 1) * gap;
      if (needed > actions.clientWidth) row.classList.add("modern-live-volume-compact");
      let occupied = needed;
      const available = actions.clientWidth;
      for (const b of buttons.slice().reverse()) {
        if (occupied <= available) break;
        if (["channels", "more", "play"].includes(b.dataset.modernAction)) continue;
        occupied -= b.offsetWidth + gap;
        b.hidden = true;
      }
      overflowActions = buttons.filter(b => b.hidden).map(b => b.dataset.modernAction);
      if (focused?.hidden && buttons.includes(focused)) actions.querySelector('[data-modern-action="more"]')?.focus();
      if (view === "more" && !subMenu && oldOverflow !== overflowActions.join()) drawPanel();
    }
    new ResizeObserver(fitActions).observe(bar);
    function button(action, playing) {
      const name = action === "play" && playing ? "pause" : action;
      const b = bind(label(name), () => runAction(action), "modern-live-icon", icons[name]);
      b.dataset.modernAction = action;
      if (action === "seekBack" || action === "seekForward") {
        const svg = b.querySelector("svg");
        const digits = doc.createElementNS("http://www.w3.org/2000/svg", "text");
        digits.setAttribute("x", "12"); digits.setAttribute("y", "17.5"); digits.setAttribute("text-anchor", "middle");
        digits.setAttribute("font-size", "7"); digits.setAttribute("font-weight", "800"); digits.textContent = "30";
        svg.append(digits);
      }
      return b;
    }
    function drawBar(playing, seekable) {
      const row = data.channel;
      bar.classList.toggle("modern-live-glass", data.style === "panel");
      const items = [];
      if (row) {
        const head = el("div", "modern-live-head");
        const station = el("div", "modern-live-station");
        const name = el("div", "modern-live-copy");
        name.append(el("strong", "modern-live-name", row.name));
        if (row.quality) name.append(el("span", "modern-live-quality", row.quality));
        station.append(image(row), name);
        const listings = el("div", "modern-live-listings");
        const line = (time, tag, title, cls) => {
          const line = el("div", `modern-live-epg ${cls}`);
          line.append(el("time", "", time), el("span", "modern-live-tag", tag), el("span", "modern-live-epg-title", title));
          return line;
        };
        if (data.replay != null) listings.append(line("", label("replay"), data.replay, ""));
        else listings.append(line(row.startTime || row.times, label("live"), row.now || label("empty"), "modern-live-current"));
        if (data.replay == null && row.next) listings.append(line(row.nextTime, label("next"), row.next, "modern-live-next"));
        head.append(station, listings, el("div", "modern-live-times", data.timeLeft));
        items.push(head);
      }
      const timeline = el("div", "modern-live-timeline");
      if (seekable) timeline.append(api.seek);
      else if (api.seek.parentNode !== originalSeek) originalSeek.insertBefore(api.seek, seekAnchor);
      if (!seekable && data.replay == null && row?.now) {
        const prog = el("progress", "modern-live-progress");
        prog.max = 1; prog.value = Number(row.progress) || 0; prog.setAttribute("aria-label", row.now);
        timeline.append(prog);
      }
      if (timeline.childElementCount) items.push(timeline);
      const actionRow = el("div", "modern-live-action-row");
      const controls = el("div", "modern-live-actions");
      for (const action of order) {
        if (["play", "more"].includes(action) || (["seekBack", "seekForward"].includes(action) ? seekable : data.actions.includes(action))) {
          controls.append(button(action, playing));
        }
      }
      actionRow.append(controls, api.volumeControl);
      items.push(actionRow);
      if (data.quickTabs?.length > 1) {
        const tabs = el("div", "modern-live-tabs");
        for (const tab of data.quickTabs) {
          const b = bind(tab.title, () => post("quick", tab.token), "modern-live-pill");
          b.setAttribute("aria-pressed", tab.token === data.selectedQuick);
          tabs.append(b);
        }
        items.push(tabs);
      }
      if (data.quick?.length) {
        const quick = el("div", "modern-live-quick");
        for (const row of data.quick) {
          const b = bind("", () => tune(row), "modern-live-card");
          b.dataset.rowToken = row.token;
          b.setAttribute("aria-current", row.playing);
          b.append(image(row), el("span", "", row.name));
          quick.append(b);
        }
        items.push(quick);
      }
      const focused = doc.activeElement?.dataset;
      const scroll = bar.querySelector(".modern-live-quick")?.scrollLeft || 0;
      bar.replaceChildren(...items);
      fitActions();
      const list = bar.querySelector(".modern-live-quick");
      if (list) list.scrollLeft = scroll;
      if (focused?.modernAction) bar.querySelector(`[data-modern-action="${focused.modernAction}"]`)?.focus({ preventScroll: true });
      else if (focused?.rowToken && list) list.querySelector(`[data-row-token="${focused.rowToken}"]`)?.focus({ preventScroll: true });
    }
    function pager(verb, index, more) {
      const h = el("div", "modern-live-pages");
      if (index > 0) h.append(bind(label("previousPage"), () => post(verb, index - 1), "modern-live-pill"));
      if (more) h.append(bind(label("nextPage"), () => post(verb, index + 1), "modern-live-pill"));
      return h;
    }
    function submenu(name) {
      subMenu = name;
      drawPanel();
      (panel.querySelector("input") || panel.querySelector("button"))?.focus({ preventScroll: true });
    }
    function optionContent() {
      const list = el("div", "modern-live-menu");
      if (subMenu === "groups") {
        for (const group of data.optionGroups || []) {
          const entry = bind(group.name, () => post("optionGroup", group.token), "modern-live-menu-item");
          entry.setAttribute("aria-pressed", group.selected);
          list.append(entry);
        }
        list.append(bind(label("newGroup"), () => submenu("newGroup"), "modern-live-menu-item"),
          pager("optionGroupPage", data.optionGroupPage, data.moreOptionGroups));
        return list;
      }
      if (["rename", "number", "newGroup"].includes(subMenu)) {
        const verb = subMenu;
        const revision = data.revision;
        const form = el("form", "modern-live-edit");
        const input = el("input");
        input.setAttribute("aria-label", label(verb));
        input.maxLength = verb === "number" ? 10 : 128;
        if (verb === "number") input.inputMode = "numeric";
        input.value = verb === "rename" ? data.channel.name : verb === "number" && data.channel.number > 0 ? String(data.channel.number) : "";
        const save = bind(label("save"), () => form.requestSubmit(), "modern-live-menu-item");
        const cancel = bind(label("cancel"), close, "modern-live-menu-item");
        const normalize = () => {
          const value = input.value.trim();
          save.disabled = /[\x00-\x1f\x7f-\x9f]/.test(value) || (verb === "newGroup" && !value) ||
            (verb === "number" && value !== "" && (!/^\d+$/.test(value) || Number(value) < 1 || Number(value) > 2147483647));
          return value;
        };
        input.addEventListener("input", normalize);
        form.addEventListener("submit", e => {
          e.preventDefault();
          const value = normalize();
          if (!save.disabled) { api.send(`liveTv:${verb}:${encodeEdit(value)}`, revision); close(); }
        });
        form.append(input, save, cancel);
        normalize();
        return form;
      }
      for (const action of ["favorite", "groups", "rename", "number", "hide", "record", "startOver"]) {
        if (!["groups", "rename", "number"].includes(action) && !data.actions.includes(action)) continue;
        list.append(bind(label(action), () => {
          if (["groups", "rename", "number"].includes(action)) submenu(action);
          else { post(action); if (action === "hide" || action === "startOver") close(); }
        }, "modern-live-menu-item", icons[action] || (action === "groups" ? icons.guide : "#icon-build")));
      }
      return list;
    }
    function drawPanel() {
      if (!view) { panel.replaceChildren(); return; }
      const oldList = panel.querySelector(".modern-live-list");
      const rowFocus = panel.contains(doc.activeElement) ? doc.activeElement?.dataset?.rowToken : null;
      const scroll = oldList?.scrollTop || 0;
      const title = detail?.now || detail?.name || label(subMenu || view);
      const heading = el("header", "modern-live-panel-head");
      heading.append(el("strong", "", title), bind(label("close"), close, "modern-live-pill", icons.close));
      const items = [heading];
      panel.classList.toggle("modern-live-backups", view === "backups");
      panel.setAttribute("aria-label", title);
      if (view === "options") {
        if (data.openPanel === "options" && data.actions.includes("options") && data.channel) {
          if (!subMenu) items.push(el("div", "modern-live-option-channel", data.channel.name));
          items.push(optionContent());
        }
      } else if (subMenu) {
        const list = el("div", "modern-live-menu");
        const options = subMenu === "sync" ? [[0, label("syncEarlier")], [1, label("syncLater")], [2, label("syncReset")]] :
          [[0, label(subMenu === "sleep" ? "off" : "untilEnd")], ...[15, 30, 60, 120].map(n => [n, label("minutes").replace("{n}", n)])];
        for (const [arg, text] of options) list.append(bind(text, () => { post(subMenu, arg); subMenu = null; drawPanel(); focusFirst(); }, "modern-live-menu-item"));
        items.push(list);
      } else if (view === "more") {
        const list = el("div", "modern-live-menu");
        const entries = ["previousChannel", "record", "audio", "subtitles", "favorite", "startOver", "multiview", "recordUntil", "sleep", "sync", "reload", "hide", "options"];
        for (const action of new Set([...entries.filter(a => data.actions.includes(a)), ...overflowActions])) {
          list.append(bind(action === "sleep" && data.sleepOn ? `${label(action)} · ${label("on")}` : label(action), () => {
            if (action === "options") { open("options"); return; }
            if (["sleep", "sync", "recordUntil"].includes(action)) { subMenu = action; drawPanel(); focusFirst(); return; }
            close();
            runAction(action);
          }, `modern-live-menu-item ${["record", "audio", "subtitles", "favorite"].includes(action) ? "modern-live-gear-tile" : ""}`, icons[action] || (action === "options" ? icons.more : icons.record)));
        }
        list.append(bind(`${label("style")}  ·  ${label(data.style === "panel" ? "panel" : "fade")}`,
          () => post("style"), "modern-live-menu-item modern-live-menu-style", "#icon-build"));
        for (const command of api.menu()) {
          list.append(bind(command.label, () => { close(); command.run(); }, "modern-live-menu-item", command.symbol || icons.details));
        }
        items.push(list);
      } else if (detail) {
        const content = el("div", "modern-live-details");
        content.append(el("div", "", [detail.name, detail.times].filter(Boolean).join("  ·  ")),
          el("p", "", detail.description || label("empty")));
        if (detail.next) content.append(el("div", "", [label("next"), detail.nextTime, detail.next].filter(Boolean).join("  ")));
        content.append(bind(label("play"), () => tune(detail), "modern-live-pill"));
        items.push(content);
      } else if (view === data.openPanel) {
        if (view === "channels" || view === "guide") {
          const tabs = el("div", "modern-live-tabs");
          for (const tab of data.tabs) {
            const b = bind(tab.title, () => { if (oldList) oldList.scrollTop = 0; post("category", tab.token); }, "modern-live-pill");
            b.setAttribute("aria-pressed", tab.token === data.selectedCategory);
            tabs.append(b);
          }
          tabs.append(pager("categoryPage", data.categoryPage, data.moreCategories));
          items.push(tabs);
        }
        const list = oldList || el("div", "modern-live-list");
        list.onscroll = null;
        const rows = el("div", "modern-live-virtual-rows");
        const total = data.rowCount || data.rows.length;
        rows.style.height = `${total * 64}px`;
        list.replaceChildren(rows);
        let pendingPage = null;
        const renderWindow = () => {
          const start = Math.max(0, Math.floor(list.scrollTop / 64) - 2);
          const end = start + Math.ceil((list.clientHeight || 650) / 64) + 5;
          const pageSize = data.pageSize || 24;
          const offset = data.page || 0;
          const request = Math.min(start, Math.max(0, total - pageSize));
          if ((start < offset || (end > offset + pageSize && offset + pageSize < total)) && pendingPage !== request) {
            pendingPage = request; post("page", request);
          }
          for (const child of Array.from(rows.children)) {
            if (Number(child.dataset.index) < start || Number(child.dataset.index) >= end) child.remove();
          }
          for (let i = start; i < end; i++) {
            const row = data.rows[i - offset];
            if (!row || rows.querySelector(`[data-index="${i}"]`)) continue;

          const line = el("div", "modern-live-list-line");
          line.dataset.index = i;
          line.style.top = `${i * 64}px`;
          const b = bind("", () => tune(row), "modern-live-list-row");
          b.dataset.rowToken = row.token;
          b.setAttribute("aria-current", row.playing);
          const c = el("span", "modern-live-copy");
          c.append(el("strong", "", [safeImageUrl(row.logo) && row.number > 0 ? row.number : "", row.name].filter(Boolean).join("  ·  ")),
            el("span", "modern-live-now", row.now || label("empty")));
          b.append(image(row), c);
          if (view === "guide" && row.next) c.append(el("span", "modern-live-now", [row.nextTime, row.next].filter(Boolean).join("  ")));
          if (row.heading) {
            const provider = el("span", "modern-live-row-tag", row.heading);
            provider.title = row.heading;
            b.append(provider);
          }
          if (row.quality) b.append(el("span", "modern-live-row-quality", row.quality));
          const show = () => { detail = row; drawPanel(); focusFirst(); };
          b.addEventListener("contextmenu", e => { e.preventDefault(); show(); });
          line.append(b, bind(label("details"), show, "modern-live-pill", icons.details));
          rows.append(line);
          }
        };
        list.onscroll = renderWindow;
        items.push(list);
      }
      const wasFocused = panel.contains(doc.activeElement);
      panel.replaceChildren(...items);
      const list = panel.querySelector(".modern-live-list");
      if (list) { list.scrollTop = scroll; list.onscroll?.(); }
      if (rowFocus) (panel.querySelector(`[data-row-token="${rowFocus}"]`) || panel.querySelector("button"))?.focus({ preventScroll: true });
      else if (wasFocused) focusFirst();
    }
    function wakeGoalOverlay(show) {
      // Linux only composites hidden chrome during its bounded feedback window.
      const linuxOverlay = !!window.webkit?.messageHandlers?.overlayDirty;
      if ((!show || !linuxOverlay) && goalWakeTimer) {
        clearInterval(goalWakeTimer);
        goalWakeTimer = null;
      } else if (show && linuxOverlay && !goalWakeTimer) {
        const wake = () => api.send("keyboardLiveTvFeedback", 0);
        wake();
        goalWakeTimer = setInterval(wake, 1000);
      }
    }
    function render(next, state, blocked, opening) {
      const active = !!next && !!next.enabled && !state.isInPip;
      root.classList.toggle("modern-live-active", active);

      surface.hidden = !active || blocked || opening;
      if (!active) {
        view = ""; detail = null; subMenu = null; lastStateKey = null;
        if (api.seek.parentNode !== originalSeek) originalSeek.insertBefore(api.seek, seekAnchor);
        if (api.volumeControl.parentNode !== originalVolume) originalVolume.insertBefore(api.volumeControl, volumeAnchor);
        bar.replaceChildren(); panel.replaceChildren(); goal.replaceChildren(); score.textContent = "";
        lastGoal = null; data = null; overflowActions = [];
        wakeGoalOverlay(false);
        return;
      }
      data = next;
      const key = data;
      const seekable = !!state.liveTimeshiftTimeline || (data.replay != null && state.durationMs > 0);
      if (key !== lastStateKey || lastSeekable !== seekable) {
        if (detail) detail = data.rows.find(row => row.token === detail.token);
        if (view === "options" && !data.actions.includes("options")) { view = ""; subMenu = null; post("close"); }
        const preserveEdit = view === "options" && panel.querySelector("form") && key.revision === lastStateKey?.revision;
        surface.style.setProperty("--ml-accent", data.accent);
        surface.style.setProperty("--ml-card", data.card);
        surface.style.setProperty("--ml-bg", data.background);
        drawBar(state.isPlaying, seekable);
        lastSeekable = seekable;
        if (!preserveEdit) drawPanel();
        score.textContent = data.score || "";
        const goalKey = JSON.stringify(data.goal);
        if (goalKey !== lastGoal) {
          lastGoal = goalKey;
          goal.replaceChildren(...(data.goal || []).map((text, i) => el(i ? "span" : "strong", "", text)));
        }
        lastStateKey = key;
      } else if (lastPlaying !== state.isPlaying) {
        const old = bar.querySelector('[data-modern-action="play"]');
        const replacement = button("play", state.isPlaying);
        const focused = doc.activeElement === old;
        if (old) replacement.hidden = old.hidden;
        old?.replaceWith(replacement);
        if (focused) replacement.focus({ preventScroll: true });
      }
      lastPlaying = state.isPlaying;
      bar.classList.toggle("modern-live-bar-hidden", !state.controlsVisible || !!view || blocked);
      bar.inert = !state.controlsVisible || !!view || blocked;
      surface.classList.toggle("modern-live-panel-open", !!view && !blocked);
      panel.hidden = !view || blocked;
      score.hidden = !!view || !data.score || !state.controlsVisible || !!data.goal;
      goal.hidden = !!view || !data.goal;
      wakeGoalOverlay(!surface.hidden && !goal.hidden && !state.controlsVisible);
    }
    surface.addEventListener("pointerdown", e => { if (e.target === panel) e.stopPropagation(); });
    surface.addEventListener("wheel", e => {
      const row = e.target.closest(".modern-live-quick, .modern-live-tabs, .modern-live-actions");
      if (row && !e.deltaX && row.scrollWidth > row.clientWidth) {
        row.scrollLeft += e.deltaY;
        e.preventDefault();
      }
      if (!e.target.closest("#seek, .volume-control")) e.stopPropagation();
    }, { passive: false });
    function key(e) {
      if (!data || surface.hidden) return false;
      if (e.key === "Escape" && view) return close();
      if (view && e.key === "Tab") {
        const items = Array.from(panel.querySelectorAll("input:not([disabled]), button:not([disabled])"));
        const i = items.indexOf(doc.activeElement);
        if (items.length) items[(i + (e.shiftKey ? -1 : 1) + items.length) % items.length].focus();
        return true;
      }
      if (e.target?.matches?.("input, textarea")) return false;
      if (view && e.key === " ") {
        if (doc.activeElement?.tagName === "BUTTON") doc.activeElement.click();
        return true;
      }
      if (!e.key.startsWith("Arrow") || (!view && !bar.contains(doc.activeElement))) return false;
      // The bar is one row: Up and Down still change the channel after one of its buttons was used.
      if (!view && ["ArrowUp", "ArrowDown"].includes(e.key)) return false;
      const direction = ["ArrowLeft", "ArrowUp"].includes(e.key) ? -1 : 1;
      const inList = doc.activeElement?.closest(".modern-live-list");
      const buttons = Array.from((inList && ["ArrowUp", "ArrowDown"].includes(e.key) ? inList : view ? panel : bar)
        .querySelectorAll(inList && ["ArrowUp", "ArrowDown"].includes(e.key) ? ".modern-live-list-row" : "button"));
      const i = buttons.indexOf(doc.activeElement);
      buttons[Math.min(Math.max(i + direction, 0), buttons.length - 1)]?.focus();
      return true;
    }
    return { render, key, panelOpen: () => !!view };
  }
  return { create, safeImageUrl, encodeEdit };
})();
if (typeof module !== "undefined") module.exports = ModernLiveTv;
