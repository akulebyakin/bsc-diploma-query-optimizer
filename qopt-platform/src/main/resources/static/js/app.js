/*
 * Small progressive enhancements for the server-rendered pages (ADR 0007): dialogs, toasts, password toggle,
 * client-side field checks and the htmx conventions of issue #59. Every page works without this script.
 */
(function () {
  "use strict";

  /* ---- Dialogs: native <dialog> traps focus; Esc cancels; focus returns to the trigger ---- */
  document.addEventListener("click", function (event) {
    var opener = event.target.closest("[data-dialog-open]");
    if (opener) {
      var dialog = document.getElementById(opener.getAttribute("data-dialog-open"));
      if (dialog && typeof dialog.showModal === "function") {
        dialog.qoTrigger = opener;
        dialog.showModal();
        var first = dialog.querySelector("[autofocus], input, select, textarea, button:not([data-danger])");
        if (first) { first.focus(); }
      }
      return;
    }
    var closer = event.target.closest("[data-dialog-close]");
    if (closer) {
      var parent = closer.closest("dialog");
      if (parent) { parent.close(); }
    }
  });
  document.addEventListener("close", function (event) {
    var dialog = event.target;
    if (dialog.tagName === "DIALOG" && dialog.qoTrigger) {
      dialog.qoTrigger.focus();
      dialog.qoTrigger = null;
    }
  }, true);

  /* ---- Toasts: 6 s, paused while hovered or focused, can be closed ---- */
  function showToast(tone, message) {
    var region = document.getElementById("toast-region");
    if (!region) { return; }
    var toast = document.createElement("div");
    toast.className = "toast toast-" + tone;
    toast.innerHTML = '<svg class="icon" aria-hidden="true"><use href="/icons/sprite.svg#' +
      (tone === "error" ? "circle-alert" : "circle-check") + '"/></svg><p></p>' +
      '<button type="button" class="icon-btn" aria-label="Close"><svg class="icon" aria-hidden="true">' +
      '<use href="/icons/sprite.svg#x"/></svg></button>';
    toast.querySelector("p").textContent = message;
    region.appendChild(toast);
    var remaining = 6000, started = Date.now(), timer;
    function start() { started = Date.now(); timer = setTimeout(function () { toast.remove(); }, remaining); }
    function pause() { clearTimeout(timer); remaining -= Date.now() - started; }
    toast.addEventListener("mouseenter", pause);
    toast.addEventListener("mouseleave", start);
    toast.addEventListener("focusin", pause);
    toast.addEventListener("focusout", start);
    toast.querySelector("button").addEventListener("click", function () { toast.remove(); });
    start();
  }
  window.qoToast = showToast;
  document.addEventListener("DOMContentLoaded", function () {
    document.querySelectorAll("[data-toast]").forEach(function (el) {
      showToast(el.getAttribute("data-toast-tone") || "success", el.getAttribute("data-toast"));
      el.remove();
    });
  });

  /* ---- Password fields: Show / Hide ---- */
  document.addEventListener("click", function (event) {
    var toggle = event.target.closest("[data-password-toggle]");
    if (!toggle) { return; }
    var input = document.getElementById(toggle.getAttribute("data-password-toggle"));
    var hidden = input.type === "password";
    input.type = hidden ? "text" : "password";
    toggle.textContent = hidden ? "Hide" : "Show";
    toggle.setAttribute("aria-pressed", String(hidden));
  });

  /* ---- Field checks on leaving the field and on submit (messages come from data-* attributes) ---- */
  function checkField(input) {
    var field = input.closest(".field");
    var error = field && field.querySelector(".field-error");
    if (!error) { return true; }
    var message = "";
    var value = input.value.trim();
    if (input.required && value === "") {
      message = input.getAttribute("data-msg-required");
    } else if (input.type === "email" && value !== "" &&
        !/^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test(value)) {
      message = input.getAttribute("data-msg-format");
    }
    error.querySelector("span").textContent = message || "";
    error.hidden = !message;
    field.classList.toggle("is-invalid", Boolean(message));
    input.setAttribute("aria-invalid", message ? "true" : "false");
    return !message;
  }
  document.addEventListener("focusout", function (event) {
    if (event.target.matches("[data-validate]") && event.target.value !== "") { checkField(event.target); }
  });
  document.addEventListener("submit", function (event) {
    var form = event.target;
    var inputs = form.querySelectorAll("[data-validate]");
    if (!inputs.length) { return; }
    var firstInvalid = null;
    inputs.forEach(function (input) { if (!checkField(input) && !firstInvalid) { firstInvalid = input; } });
    if (firstInvalid) {
      event.preventDefault();
      firstInvalid.focus();
      return;
    }
    form.querySelectorAll("button[type=submit]").forEach(function (b) { b.setAttribute("data-loading", ""); });
  });

  /* ---- Focus the first alert banner after a page load (errors are read by screen readers first) ---- */
  document.addEventListener("DOMContentLoaded", function () {
    var alert = document.querySelector("[data-focus-on-load]");
    if (alert) { alert.focus(); }
  });


  /* ---- Copy buttons: data-copy="#id" copies that element's text; "Copied" for 2 s, ERR-04 if blocked ---- */
  document.addEventListener("click", function (event) {
    var button = event.target.closest("[data-copy]");
    if (!button) { return; }
    var source = document.querySelector(button.getAttribute("data-copy"));
    if (!source) { return; }
    var label = button.getAttribute("aria-label");
    function done(ok) {
      if (ok) {
        button.setAttribute("aria-label", "Copied");
        button.setAttribute("title", "Copied");
        setTimeout(function () { button.setAttribute("aria-label", label); button.setAttribute("title", "Copy"); }, 2000);
        showToast("success", document.body.getAttribute("data-msg-s02") || "Copied.");
      } else {
        var range = document.createRange();
        range.selectNodeContents(source);
        window.getSelection().removeAllRanges();
        window.getSelection().addRange(range);
        showToast("error", document.body.getAttribute("data-msg-err04") || "Could not copy automatically.");
      }
    }
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(source.textContent).then(function () { done(true); }, function () { done(false); });
    } else {
      done(false);
    }
  });

  /* ---- Problems (SCR-05): whole row opens the details; narrow windows get the full page; arrows; Esc ---- */
  var pendingFocus = null;
  function narrow() { return window.innerWidth < 1280; }
  document.addEventListener("click", function (event) {
    var link = event.target.closest(".row-link");
    if (link && narrow() && link.getAttribute("data-full")) {
      event.preventDefault();
      event.stopImmediatePropagation();
      window.location.href = link.getAttribute("data-full");
      return;
    }
    if (link) { pendingFocus = link.id; return; }
    var row = event.target.closest(".problem-row");
    if (row && !event.target.closest("a, button")) {
      var rowLink = row.querySelector(".row-link");
      if (rowLink) { rowLink.click(); }
    }
  }, true);
  document.addEventListener("keydown", function (event) {
    var link = event.target.closest && event.target.closest(".row-link");
    if (link && (event.key === "ArrowDown" || event.key === "ArrowUp")) {
      var row = link.closest("tr");
      var next = event.key === "ArrowDown" ? row.nextElementSibling : row.previousElementSibling;
      var nextLink = next && next.querySelector(".row-link");
      if (nextLink) {
        event.preventDefault();
        nextLink.focus();
        if (document.querySelector("[data-pane]")) { nextLink.click(); }
      }
    } else if (event.key === "Escape" && !document.querySelector("dialog[open]")) {
      var pane = document.querySelector("[data-pane]");
      var close = pane && pane.querySelector("[data-pane-close]");
      if (close) {
        pendingFocus = "row-" + pane.getAttribute("data-selected");
        close.click();
      }
    }
  });
  document.addEventListener("click", function (event) {
    var close = event.target.closest("[data-pane-close]");
    if (close && !pendingFocus) {
      var pane = close.closest("[data-pane]");
      pendingFocus = pane ? "row-" + pane.getAttribute("data-selected") : null;
    }
    if (event.target.closest("[data-reset-filters]")) {
      var form = document.getElementById("problem-filters");
      if (form) {
        form.reset();
        form.querySelectorAll("select").forEach(function (s) { s.selectedIndex = 0; });
      }
    }
  });
  document.addEventListener("htmx:afterSwap", function () {
    if (pendingFocus) {
      var target = document.getElementById(pendingFocus);
      pendingFocus = null;
      if (target) { target.focus(); }
    }
  });


  /* ---- SCR-07: runs per variant stepper; V-07 / V-08 on leaving the field and on submit; steps echo the number ---- */
  function runsInput() { return document.querySelector("[data-runs]"); }
  function checkRuns(input) {
    var field = input.closest(".field");
    var error = field.querySelector(".field-error");
    var raw = input.value.trim();
    var n = Number(raw);
    var min = Number(input.getAttribute("data-min")), max = Number(input.getAttribute("data-max"));
    var message = raw === "" ? input.getAttribute("data-msg-required")
      : (!/^\d+$/.test(raw) || n < min || n > max) ? input.getAttribute("data-msg-range") : "";
    error.querySelector("span").textContent = message;
    error.hidden = !message;
    field.classList.toggle("is-invalid", Boolean(message));
    input.setAttribute("aria-invalid", message ? "true" : "false");
    if (!message) {
      document.querySelectorAll("[data-runs-echo]").forEach(function (e) { e.textContent = String(n); });
    }
    return !message;
  }
  document.addEventListener("click", function (event) {
    var step = event.target.closest("[data-step]");
    var input = runsInput();
    if (!step || !input) { return; }
    var n = parseInt(input.value, 10);
    var min = Number(input.getAttribute("data-min")), max = Number(input.getAttribute("data-max"));
    n = isNaN(n) ? min : n + Number(step.getAttribute("data-step"));
    input.value = String(Math.max(min, Math.min(max, n)));
    checkRuns(input);
  });
  document.addEventListener("focusout", function (event) {
    if (event.target.matches && event.target.matches("[data-runs]")) { checkRuns(event.target); }
  });
  document.addEventListener("input", function (event) {
    if (event.target.matches && event.target.matches("[data-runs]") && /^\d+$/.test(event.target.value.trim())) {
      var n = Number(event.target.value.trim());
      if (n >= Number(event.target.getAttribute("data-min")) && n <= Number(event.target.getAttribute("data-max"))) {
        // clear an error while typing: removing it on focusout would move the button under the pointer mid-click
        checkRuns(event.target);
      }
    }
  });
  document.addEventListener("submit", function (event) {
    var input = event.target.querySelector("[data-runs]");
    if (input && !checkRuns(input)) {
      event.preventDefault();
      event.stopImmediatePropagation();
      input.focus();
    }
  }, true);

  /* ---- SCR-09: a dialog that came back with an error opens again; details keep their state in ?open= ---- */
  document.addEventListener("DOMContentLoaded", function () {
    var dialog = document.querySelector("dialog[data-open-on-load]");
    if (dialog && typeof dialog.showModal === "function") {
      dialog.showModal();
      var invalid = dialog.querySelector(".is-invalid textarea, .is-invalid input");
      if (invalid) { invalid.focus(); }
    }
  });
  document.addEventListener("toggle", function (event) {
    var details = event.target;
    if (!details.matches || !details.matches("details[data-detail]")) { return; }
    var open = Array.prototype.map.call(document.querySelectorAll("details[data-detail][open]"),
      function (d) { return d.getAttribute("data-detail"); });
    var url = new URL(window.location.href);
    url.searchParams.delete("finished");
    if (open.length) { url.searchParams.set("open", open.join(",")); } else { url.searchParams.delete("open"); }
    history.replaceState(null, "", url.toString());
  }, true);

  /* ---- Lists: filters apply on change; a click anywhere in a row follows its link ---- */
  document.addEventListener("change", function (event) {
    var form = event.target.closest && event.target.closest("form[data-autosubmit]");
    if (form) { form.submit(); }
  });
  document.addEventListener("click", function (event) {
    var row = event.target.closest(".link-row");
    if (row && !event.target.closest("a, button")) {
      var link = row.querySelector("a.row-link");
      if (link) { link.click(); }
    }
  });

  /* ---- htmx conventions ---- */
  document.addEventListener("htmx:configRequest", function (event) {
    var header = document.querySelector("meta[name=csrf-header]");
    var token = document.querySelector("meta[name=csrf-token]");
    if (header && token) { event.detail.headers[header.content] = token.content; }
  });
  document.addEventListener("htmx:sendError", function () {
    var banner = document.getElementById("connection-banner");
    if (banner) { banner.hidden = false; }
  });
  document.addEventListener("htmx:afterRequest", function (event) {
    var banner = document.getElementById("connection-banner");
    if (banner && event.detail.xhr && event.detail.xhr.status > 0) { banner.hidden = true; }
  });
  document.addEventListener("htmx:beforeSwap", function (event) {
    var status = event.detail.xhr.status;
    if (status === 401) {
      window.location.href = event.detail.xhr.getResponseHeader("HX-Redirect") || "/login?expired";
      event.detail.shouldSwap = false;
    } else if (status >= 400 && event.detail.xhr.getResponseHeader("X-Qo-Error-Fragment")) {
      // the server answered with an error banner fragment: show it in the page alerts, keep the user's input
      event.detail.shouldSwap = true;
      event.detail.isError = false;
      event.detail.target = document.getElementById("page-alerts");
      event.detail.swapOverride = "innerHTML";
    }
  });
}());
