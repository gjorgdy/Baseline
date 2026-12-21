import { afterEach, expect, it, vi } from "vitest";

afterEach(() => {
  document.cookie = "baseline-admin-theme=; Max-Age=0; Path=/";
  document.body.replaceChildren();
  vi.resetModules();
});

it("[Trait ('TestID', 'VCS-UT-THM-001')] migrates the saved AMOLED theme to Clean Darker", async () => {
  const themeSelect = document.createElement("select");
  themeSelect.id = "theme-select";
  themeSelect.innerHTML = '<option value="clean-dark">Clean Dark</option><option value="clean-darker">Clean Darker</option>';
  const themeStylesheet = document.createElement("link");
  themeStylesheet.id = "theme-stylesheet";
  document.body.append(themeSelect, themeStylesheet);
  document.cookie = "baseline-admin-theme=amoled; Path=/";
  document.addEventListener("baseline-admin-theme-state", event => {
    themeSelect.value = event.detail.theme;
  });

  const { initializeTheme } = await import("../../src/main/resources/eu/hexasis/baseline/admin/js/theme.js");
  initializeTheme();

  expect(themeStylesheet.getAttribute("href")).toBe("/themes/clean-darker.css");
  expect(themeSelect.value).toBe("clean-darker");
  expect(document.cookie).toContain("baseline-admin-theme=clean-darker");
});