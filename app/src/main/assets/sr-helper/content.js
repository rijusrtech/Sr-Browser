"use strict";
browser.runtime.sendMessage({ type: "page" });
window.addEventListener("DOMContentLoaded", () => {
  const link = document.querySelector('link[rel~="icon"]');
  const icon = link ? link.href : location.origin + "/favicon.ico";
  browser.runtime.sendMessage({ type: "icon", icon });
}, { once: true });
