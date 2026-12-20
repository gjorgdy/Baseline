import { afterEach, expect, it, vi } from "vitest";
import { initializeFilterClearButtons } from "../../src/main/resources/eu/hexasis/baseline/admin/js/filter-clear.js";

afterEach(() => {
  document.body.replaceChildren();
  window.history.replaceState({}, "", "/");
});

it("[Trait ('TestID', 'VCS-UT-WEB-002')] adds accessible clear actions that restore controls and emit filter events", () => {
  document.body.innerHTML = `
    <label for="user-search">Search users</label>
    <input id="user-search" type="search" aria-label="Search users">
    <label for="date-range">Date range</label>
    <select id="date-range" data-filter-clear data-clear-value="7d">
      <option value="">All time</option><option value="7d" selected>Last 7 days</option><option value="24h">Last 24 hours</option>
    </select>`;
  initializeFilterClearButtons();

  const search = document.querySelector('input[type="search"]');
  const searchClearButton = search.closest(".filter-control-with-clear").querySelector("[data-filter-clear-button]");
  const searchClearIcon = searchClearButton.querySelector("svg");
  expect(searchClearIcon.getAttribute("aria-hidden")).toBe("true");
  expect(searchClearIcon.querySelector("path").getAttribute("d")).toBe("M4 4l8 8M12 4l-8 8");
  const searchInputListener = vi.fn();
  search.addEventListener("input", searchInputListener);
  expect(searchClearButton.disabled).toBe(true);
  search.value = "Alex";
  search.dispatchEvent(new Event("input", { bubbles: true }));
  expect(searchClearButton.disabled).toBe(false);
  searchClearButton.click();
  expect(search.value).toBe("");
  expect(searchClearButton.getAttribute("aria-label")).toBe("Clear Search users");
  expect(searchClearButton.disabled).toBe(true);
  expect(searchInputListener).toHaveBeenCalledTimes(2);

  const range = document.querySelector("select");
  const rangeClearButton = range.closest(".filter-control-with-clear").querySelector("[data-filter-clear-button]");
  const rangeChangeListener = vi.fn();
  range.addEventListener("change", rangeChangeListener);
  expect(rangeClearButton.disabled).toBe(true);
  range.value = "24h";
  range.dispatchEvent(new Event("change", { bubbles: true }));
  expect(rangeClearButton.disabled).toBe(false);
  rangeClearButton.click();
  expect(range.value).toBe("7d");
  expect(rangeClearButton.disabled).toBe(true);
  expect(rangeChangeListener).toHaveBeenCalledTimes(2);
});

it("[Trait ('TestID', 'VCS-UT-WEB-003')] removes configured URL query parameters when a control is cleared", () => {
  window.history.replaceState({}, "", "/links?user=123&keep=value#section");
  document.body.innerHTML = `
    <select id="user-filter" data-filter-clear data-clear-query-params="user">
      <option value="">All users</option><option value="123" selected>Alex</option>
    </select>`;
  initializeFilterClearButtons();

  document.querySelector(".filter-clear-button").click();

  expect(window.location.pathname).toBe("/links");
  expect(window.location.search).toBe("?keep=value");
  expect(window.location.hash).toBe("#section");
});