"use strict";

const STYLE_ID = "__sb_force_dark_style";
const ROOT_CLASS = "__sb-force-dark";

const DARK_CSS = `
html.${ROOT_CLASS} {
  background: #fff !important;
  filter: invert(1) hue-rotate(180deg) !important;
}
html.${ROOT_CLASS} img,
html.${ROOT_CLASS} video,
html.${ROOT_CLASS} picture,
html.${ROOT_CLASS} canvas,
html.${ROOT_CLASS} svg,
html.${ROOT_CLASS} iframe,
html.${ROOT_CLASS} embed,
html.${ROOT_CLASS} object,
html.${ROOT_CLASS} [style*="background-image"] {
  filter: invert(1) hue-rotate(180deg) !important;
}
`;

function apply() {
  const root = document.documentElement;
  if (!root) return;
  root.classList.add(ROOT_CLASS);
  if (!document.getElementById(STYLE_ID)) {
    const style = document.createElement("style");
    style.id = STYLE_ID;
    style.textContent = DARK_CSS;
    (document.head || root).appendChild(style);
  }
}

apply();

if (document.readyState === "loading") {
  document.addEventListener("DOMContentLoaded", apply, { once: true });
} else {
  apply();
}
window.addEventListener("load", apply, { once: true });
window.addEventListener("pageshow", apply);
