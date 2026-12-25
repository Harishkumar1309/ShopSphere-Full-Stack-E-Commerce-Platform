import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";

const srcDir = resolve(process.cwd(), "src");
const appCss = readFileSync(resolve(srcDir, "App.css"), "utf-8");
const adminLayout = readFileSync(resolve(srcDir, "components/AdminLayout.jsx"), "utf-8");
const navbar = readFileSync(resolve(srcDir, "components/Navbar.jsx"), "utf-8");
const updateProduct = readFileSync(resolve(srcDir, "components/UpdateProduct.jsx"), "utf-8");
const productPage = readFileSync(resolve(srcDir, "components/Product.jsx"), "utf-8");

const hexToRgb = (hex) => {
  const clean = hex.replace("#", "");
  return [0, 2, 4].map((index) => parseInt(clean.slice(index, index + 2), 16));
};

const relativeLuminance = (hex) => {
  const [r, g, b] = hexToRgb(hex).map((channel) => {
    const value = channel / 255;
    return value <= 0.03928 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
  });
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
};

const contrastRatio = (fg, bg) => {
  const l1 = relativeLuminance(fg);
  const l2 = relativeLuminance(bg);
  return (Math.max(l1, l2) + 0.05) / (Math.min(l1, l2) + 0.05);
};

const extractVars = (block) => {
  const vars = {};
  for (const match of block.matchAll(/(--[a-z-]+):\s*(#[0-9a-fA-F]{6})/g)) {
    vars[match[1]] = match[2];
  }
  return vars;
};

describe("P1 frontend UI & theme regressions", () => {
  it("defines explicit modal surface and text colors with WCAG AA contrast in light and dark modes", () => {
    const lightBlock = appCss.match(/\.light-theme\s*\{([^}]+)\}/)?.[1] ?? "";
    const darkBlock = appCss.match(/\.dark-theme\s*\{([^}]+)\}/)?.[1] ?? "";
    const light = extractVars(lightBlock);
    const dark = extractVars(darkBlock);

    // Explicit modal background and text overrides must be present.
    expect(appCss).toMatch(/\.modal-content\s*\{[^}]*background-color:\s*var\(--surface\)/s);
    expect(appCss).toMatch(/\.modal-content\s*\{[^}]*color:\s*var\(--text\)/s);
    expect(appCss).toMatch(/\.modal-content\s+\.form-select[\s\S]*background-color:\s*var\(--surface\)/);
    expect(appCss).toMatch(/\.dark-theme\s+\.modal-content\s+\.btn-close/);

    // WCAG AA >= 4.5:1 normal text contrast in light theme.
    expect(contrastRatio(light["--text"], light["--surface"])).toBeGreaterThanOrEqual(4.5);
    expect(contrastRatio(light["--muted"], light["--surface"])).toBeGreaterThanOrEqual(4.5);
    expect(contrastRatio(light["--accent"], light["--surface"])).toBeGreaterThanOrEqual(4.5);
    expect(contrastRatio(light["--danger"], "#fff0ef")).toBeGreaterThanOrEqual(4.5);
    expect(contrastRatio(light["--text"], light["--page-bg"])).toBeGreaterThanOrEqual(4.5);

    // WCAG AA >= 4.5:1 normal text contrast in dark theme.
    expect(contrastRatio(dark["--text"], dark["--surface"])).toBeGreaterThanOrEqual(4.5);
    expect(contrastRatio(dark["--muted"], dark["--surface"])).toBeGreaterThanOrEqual(4.5);
    expect(contrastRatio(dark["--accent"], dark["--surface"])).toBeGreaterThanOrEqual(4.5);
    expect(contrastRatio("#ffd1cd", "#452321")).toBeGreaterThanOrEqual(4.5);
    expect(contrastRatio(dark["--text"], dark["--page-bg"])).toBeGreaterThanOrEqual(4.5);

    // Navbar syncs Bootstrap data-bs-theme for portal modals and native controls.
    expect(navbar).toContain('document.documentElement.setAttribute(');
    expect(navbar).toContain('"data-bs-theme"');
  });

  it("keeps admin sign-out accessible at mobile widths (<=850px) without overflowing or duplicating on desktop", () => {
    expect(adminLayout).toContain("admin-topbar-actions");
    expect(adminLayout).toContain("admin-topbar-signout");
    expect(adminLayout).toMatch(/admin-topbar-signout[\s\S]*handleLogout/);
    expect(appCss).toMatch(/\.admin-topbar-actions\s+\.admin-topbar-signout\s*\{\s*display:\s*none;/);
    expect(appCss).toMatch(/@media\s*\(max-width:\s*850px\)[\s\S]*\.admin-topbar\s*\{[^}]*flex-wrap:\s*wrap;/);
    expect(appCss).toMatch(/@media\s*\(max-width:\s*850px\)[\s\S]*\.admin-topbar-actions\s+\.admin-topbar-signout\s*\{\s*display:\s*inline-flex;/);
    expect(appCss).toMatch(/\.admin-topbar-actions\s+\.btn\s*\{[^}]*min-height:\s*44px;/);
  });

  it("sends metadata-only payload in UpdateProduct and uses timezone-safe formatDate", () => {
    expect(updateProduct).not.toContain("JSON.stringify({ ...draft");
    expect(updateProduct).not.toMatch(/stockQuantity\s*:\s*draft/);
    expect(productPage).toContain("formatDate(product.releaseDate)");
  });
});
