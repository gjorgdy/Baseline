import { expect, it, vi } from "vitest";
import { notifyRequestFailure } from "../../src/main/resources/eu/hexasis/baseline/admin/js/dom.ts";

it("[Trait ('TestID', 'VCS-UT-WEB-002')] reports connection failures in a toast", () => {
  const toastListener = vi.fn();
  document.addEventListener("baseline-admin-toast", toastListener);
  try {
    const message = notifyRequestFailure(new TypeError("Failed to fetch"), "Fallback message");

    expect(message).toBe("The Central server could not be reached. Check your connection and try again.");
    expect(toastListener).toHaveBeenCalledOnce();
    expect(toastListener.mock.calls[0][0].detail.message).toBe(message);
  } finally {
    document.removeEventListener("baseline-admin-toast", toastListener);
  }
});