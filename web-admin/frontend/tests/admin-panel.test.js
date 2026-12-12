import axe from "axe-core";
import { mount, unmount } from "svelte";
import { expect, it, vi } from "vitest";
import App from "../src/App.svelte";

function jsonResponse(body, ok = true) {
  return { ok, json: async () => body };
}

it("[Trait ('TestID', 'VCS-UT-WEB-001')] supports the audit workflow accessibly", async () => {
  const requests = [];
  let auditEntries = [{
    id: 1,
    occurredAt: "2026-10-01T10:00:00Z",
    action: "<img src=x onerror=alert(1)>",
    target: JSON.stringify({ serverId: "lobby" }),
    outcome: "success",
    operatorIdentity: "unauthenticated",
    sourceAddress: "127.0.0.1"
  }];
  const fetchMock = vi.fn(async (input, options = {}) => {
    const url = String(input);
    requests.push({ url, options });
    if (url === "/api/audit") return jsonResponse(auditEntries);
    if (url === "/api/action") {
      const request = JSON.parse(options.body);
      auditEntries = [{
        id: 2,
        occurredAt: "2026-10-01T10:01:00Z",
        action: request.action,
        target: JSON.stringify(request.fields),
        outcome: "success",
        operatorIdentity: "unauthenticated",
        sourceAddress: "127.0.0.1"
      }, ...auditEntries];
      return jsonResponse({ message: "Changes saved" });
    }
    if (url === "/api/overview") return jsonResponse({ error: "No overview fixture" }, false);
    throw new Error(`Unexpected request: ${url}`);
  });
  vi.stubGlobal("fetch", fetchMock);

  const eventSources = [];
  vi.stubGlobal("EventSource", class {
    constructor(url) {
      this.url = url;
      eventSources.push(this);
    }

    addEventListener() {}
  });

  document.head.replaceChildren(Object.assign(document.createElement("link"), { id: "theme-stylesheet" }));
  const target = document.createElement("div");
  document.body.replaceChildren(target);
  const component = mount(App, { target });

  try {
    await vi.waitFor(() => expect(eventSources).toHaveLength(1));
    target.querySelector('[data-view-target="audit"]').click();
    const auditView = target.querySelector("#view-audit");
    expect(auditView.hidden).toBe(false);
    expect(target.querySelector('[data-view-target="audit"]').classList.contains("active")).toBe(true);
    await vi.waitFor(() => expect(target.querySelector("#audit-entries").textContent)
      .toContain("<img src=x onerror=alert(1)>"));
    expect(target.querySelector("#audit-entries img")).toBeNull();

    const accessibility = await axe.run(auditView, {
      runOnly: { type: "tag", values: ["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"] },
      rules: { "color-contrast": { enabled: false } }
    });
    expect(accessibility.violations).toEqual([]);

    const actionButton = document.createElement("button");
    actionButton.type = "button";
    actionButton.className = "record-action";
    actionButton.dataset.action = "server.register";
    actionButton.dataset.fields = JSON.stringify({ serverId: "lobby" });
    target.append(actionButton);
    actionButton.click();

    await vi.waitFor(() => expect(target.querySelector("#audit-entries").textContent)
      .toContain("server.register"));
    const actionRequest = requests.find(request => request.url === "/api/action");
    expect(actionRequest.options.method).toBe("POST");
    expect(JSON.parse(actionRequest.options.body)).toEqual({
      action: "server.register",
      fields: { serverId: "lobby" }
    });
    expect(requests.some(request => request.url === "/api/audit")).toBe(true);
  } finally {
    unmount(component);
    target.remove();
    vi.unstubAllGlobals();
  }
});