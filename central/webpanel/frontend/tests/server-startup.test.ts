import { expect, it, vi } from "vitest";
import { reloadForNewServerStartup } from "../../src/main/resources/eu/hexasis/baseline/admin/js/server-startup.js";

it("[Trait ('TestID', 'VCS-UT-WEB-024')] reloads only when the received server startup time is newer", () => {
  const entries = new Map();
  const storage = {
    getItem: key => entries.get(key) ?? null,
    setItem: (key, value) => entries.set(key, value)
  };
  const reloadPage = vi.fn();

  expect(reloadForNewServerStartup("1765000000000", storage, reloadPage)).toBe(false);
  expect(entries.size).toBe(1);
  expect(reloadPage).not.toHaveBeenCalled();
  expect(reloadForNewServerStartup("1765000000000", storage, reloadPage)).toBe(false);
  expect(reloadForNewServerStartup("1764999999999", storage, reloadPage)).toBe(false);
  expect(reloadForNewServerStartup("1765000000001", storage, reloadPage)).toBe(true);
  expect(entries.values().next().value).toBe("1765000000001");
  expect(reloadPage).toHaveBeenCalledOnce();
});