import { describe, expect, it } from "vitest";
import { evidenceKind, money, percent, shortId } from "./format";

describe("format", () => {
  it("formats minor units as currency", () => {
    expect(money(123456, "USD")).toBe("$1,234.56");
    expect(money(5, "USD")).toBe("$0.05");
  });
  it("falls back when the currency code is unknown", () => {
    expect(money(100, "???")).toBe("1.00 ???");
  });
  it("formats percentages and ids", () => {
    expect(percent(0.9375)).toBe("93.8%");
    expect(shortId("812c632a-0e5d-4bbb")).toBe("812c632a");
  });
  it("splits evidence ids", () => {
    expect(evidenceKind("rule:NEW_DEVICE")).toEqual({ kind: "rule", value: "NEW_DEVICE" });
    expect(evidenceKind("txn:abc")).toEqual({ kind: "txn", value: "abc" });
  });
});
