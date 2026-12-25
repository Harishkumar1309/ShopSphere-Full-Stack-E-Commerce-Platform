import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it, vi } from "vitest";
import { fetchAllPages, unwrapPage } from "../utils/pagination";

const srcDir = resolve(process.cwd(), "src");
const read = (relativePath) => readFileSync(resolve(srcDir, relativePath), "utf-8");

describe("P3 pagination utilities", () => {
  it("unwraps standard PageResponse envelopes and empty/legacy shapes", () => {
    expect(
      unwrapPage({
        content: [{ id: 1 }],
        page: 2,
        size: 10,
        totalElements: 25,
        totalPages: 3,
        first: false,
        last: false,
      })
    ).toEqual({
      content: [{ id: 1 }],
      page: 2,
      size: 10,
      totalElements: 25,
      totalPages: 3,
      first: false,
      last: false,
    });

    expect(
      unwrapPage({
        content: [],
        page: 0,
        size: 20,
        totalElements: 0,
        totalPages: 0,
        first: true,
        last: true,
      }).content
    ).toEqual([]);
  });

  it("fetches every page sequentially when hydrating full catalog lists", async () => {
    const api = {
      get: vi
        .fn()
        .mockResolvedValueOnce({
          data: { content: [{ id: 1 }], page: 0, size: 1, totalElements: 2, totalPages: 2, first: true, last: false },
        })
        .mockResolvedValueOnce({
          data: { content: [{ id: 2 }], page: 1, size: 1, totalElements: 2, totalPages: 2, first: false, last: true },
        }),
    };
    const items = await fetchAllPages(api, "/products", { size: 1 });
    expect(items).toEqual([{ id: 1 }, { id: 2 }]);
    expect(api.get).toHaveBeenCalledTimes(2);
  });
});

describe("P3 frontend pagination integration contracts", () => {
  it("wires PaginationBar and PageResponse handling into storefront, search, orders, and admin lists", () => {
    const home = read("components/Home.jsx");
    const navbar = read("components/Navbar.jsx");
    const orders = read("components/CustomerOrders.jsx");
    const adminOrders = read("components/AdminOrders.jsx");
    const adminCustomers = read("components/AdminCustomers.jsx");
    const adminProducts = read("components/AdminProducts.jsx");
    const adminInventory = read("components/AdminInventory.jsx");
    const context = read("Context/Context.jsx");

    for (const file of [home, orders, adminOrders, adminCustomers, adminProducts]) {
      expect(file).toContain("PaginationBar");
      expect(file).toContain("unwrapPage");
    }
    expect(home).toContain('params = { page, size: 20, sort }');
    expect(navbar).toContain("unwrapPage(response.data).content");
    expect(context).toContain('fetchAllPages(axios, "/products"');
    expect(adminInventory).toContain('fetchAllPages(API, "/products"');
  });
});
