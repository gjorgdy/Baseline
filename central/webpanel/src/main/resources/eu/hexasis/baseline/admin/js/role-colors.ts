const DEFAULT_ROLE_COLOR = "#D3D3D3";
const ROLE_COLOR_PATTERN = /^#[0-9a-f]{6}$/i;

export function roleColorForDisplay(color: unknown) {
  return typeof color === "string" && ROLE_COLOR_PATTERN.test(color) ? color : DEFAULT_ROLE_COLOR;
}