import { mount, tick, unmount } from "svelte";
import { expect, it } from "vitest";
import WorldMapPage from "../src/pages/WorldMapPage.svelte";

function readViewBox(svg) {
  return svg.getAttribute("viewBox").split(" ").map(Number);
}

it("[Trait ('TestID', 'VCS-UT-MAP-001')] fits every marker and supports dynamic zoom and dragging", async () => {
  const target = document.createElement("div");
  document.body.replaceChildren(target);
  const component = mount(WorldMapPage, {
    target,
    props: {
      active: true,
      servers: [],
      status: "",
      geography: {
        locations: [
          { city: "West", latitude: 40, longitude: -120, sessionCount: 1, playerCount: 1 },
          { city: "East", latitude: -40, longitude: 120, sessionCount: 4, playerCount: 2 }
        ]
      }
    }
  });

  try {
    await tick();
    await tick();
    const svg = target.querySelector("#world-map-svg");
    const fittedViewBox = svg.getAttribute("viewBox");
    const [x, y, size] = readViewBox(svg);
    expect(size).toBeLessThan(512);
    target.querySelectorAll("#world-map-markers circle").forEach(marker => {
      const centerX = Number(marker.getAttribute("cx"));
      const centerY = Number(marker.getAttribute("cy"));
      const radius = Number(marker.getAttribute("r"));
      expect(centerX - radius).toBeGreaterThanOrEqual(x);
      expect(centerX + radius).toBeLessThanOrEqual(x + size);
      expect(centerY - radius).toBeGreaterThanOrEqual(y);
      expect(centerY + radius).toBeLessThanOrEqual(y + size);
    });

    const initialTileZoom = Number(svg.dataset.tileZoom);
    target.querySelector("#world-map-zoom-in").click();
    await tick();
    expect(readViewBox(svg)[2]).toBeLessThan(size);
    for (let index = 0; index < 3; index++) {
      target.querySelector("#world-map-zoom-in").click();
      await tick();
    }
    expect(Number(svg.dataset.tileZoom)).toBeGreaterThan(initialTileZoom);
    target.querySelectorAll("#world-map-svg image").forEach(tile => {
      expect(tile.getAttribute("href")).toContain(`/${svg.dataset.tileZoom}/`);
    });

    target.querySelector("#world-map-fit").click();
    await tick();
    expect(svg.getAttribute("viewBox")).toBe(fittedViewBox);

    const beforeWheel = readViewBox(svg)[2];
    svg.dispatchEvent(new WheelEvent("wheel", { bubbles: true, cancelable: true, deltaY: -100 }));
    await tick();
    expect(readViewBox(svg)[2]).toBeLessThan(beforeWheel);
    target.querySelector("#world-map-fit").click();
    await tick();

    const beforeDrag = readViewBox(svg);
    svg.getBoundingClientRect = () => ({ width: 512, height: 512 });
    const pointerEvent = (type, clientX, clientY) => {
      const event = new MouseEvent(type, { bubbles: true, button: 0, clientX, clientY });
      Object.defineProperty(event, "pointerId", { value: 1 });
      return event;
    };
    svg.dispatchEvent(pointerEvent("pointerdown", 100, 100));
    svg.dispatchEvent(pointerEvent("pointermove", 150, 130));
    svg.dispatchEvent(pointerEvent("pointerup", 150, 130));
    await tick();
    const afterDrag = readViewBox(svg);
    expect(afterDrag[0]).toBeLessThan(beforeDrag[0]);
    expect(afterDrag[1]).toBeLessThan(beforeDrag[1]);
    expect(svg.classList.contains("dragging")).toBe(false);
  } finally {
    unmount(component);
    target.remove();
  }
});
