import { afterEach, expect, it, vi } from "vitest";
import { initializeScrollFade } from "../../src/main/resources/eu/hexasis/baseline/admin/js/scroll-fade.js";

let stopObserving;

afterEach(() => {
  stopObserving?.();
  stopObserving = null;
  document.body.replaceChildren();
});

it("[Trait ('TestID', 'VCS-UT-SCR-001')] fades scroll regions only while they have vertical overflow", async () => {
  const container = document.createElement("div");
  container.className = "overview-list-scroll";
  let scrollHeight = 100;
  Object.defineProperties(container, {
    clientHeight: { configurable: true, get: () => 100 },
    scrollHeight: { configurable: true, get: () => scrollHeight }
  });
  document.body.append(container);

  stopObserving = initializeScrollFade();
  expect(container.classList.contains("scroll-fade-active")).toBe(false);

  scrollHeight = 140;
  container.append(document.createElement("p"));
  await vi.waitFor(() => expect(container.classList.contains("scroll-fade-active")).toBe(true));

  scrollHeight = 100;
  container.replaceChildren();
  await vi.waitFor(() => expect(container.classList.contains("scroll-fade-active")).toBe(false));
});