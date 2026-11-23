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
