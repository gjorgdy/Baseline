const SCROLL_FADE_SELECTOR = [
  ".overview-list-scroll",
  ".overview-player-activity",
  ".overview-audit-list",
  ".world-map-location-list",
  ".relay-traffic-list",
  ".relay-traffic-details-panel",
  "#relay-traffic-details",
  ".server-details-panel",
  ".server-player-list",
  ".discord-delivery-list",
  ".discord-diagnostic-list",
  "#view-audit .audit-log-table-scroll"
].join(",");
const SCROLL_FADE_CLASS = "scroll-fade-active";

export function initializeScrollFade() {
  const containers = Array.from(document.querySelectorAll(SCROLL_FADE_SELECTOR));
  if (!containers.length) return () => {};

  const updateScrollFade = () => containers.forEach(container => {
    container.classList.toggle(SCROLL_FADE_CLASS, container.scrollHeight > container.clientHeight);
  });
  updateScrollFade();

  const mutationObserver = new MutationObserver(updateScrollFade);
  mutationObserver.observe(document.body, {
    attributes: true,
    attributeFilter: ["hidden", "style"],
    childList: true,
    characterData: true,
    subtree: true
  });
  const resizeObserver = typeof ResizeObserver === "undefined" ? null : new ResizeObserver(updateScrollFade);
  containers.forEach(container => resizeObserver?.observe(container));
  window.addEventListener("resize", updateScrollFade);

  return () => {
    mutationObserver.disconnect();
    resizeObserver?.disconnect();
    window.removeEventListener("resize", updateScrollFade);
    containers.forEach(container => container.classList.remove(SCROLL_FADE_CLASS));
  };
}