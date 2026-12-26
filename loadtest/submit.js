// Constant-arrival-rate load on POST /api/transactions. Decision latency is measured afterwards from the
// database by loadtest/run.sh (k6 only sees the HTTP accept latency).
import http from "k6/http";
import { check } from "k6";
import { uuidv4 } from "https://jslib.k6.io/k6-utils/1.4.0/index.js";

const API = __ENV.API_URL || "http://transaction-service:8081";
const AUTH = __ENV.AUTH_URL || "http://case-service:8083";
const RUN = __ENV.RUN_ID || "local";
const ACCOUNTS = Number(__ENV.ACCOUNTS || 200000);

export const options = {
  scenarios: {
    submit: {
      executor: "constant-arrival-rate",
      rate: Number(__ENV.RATE || 200),
      timeUnit: "1s",
      duration: __ENV.DURATION || "60s",
      preAllocatedVUs: Number(__ENV.VUS || 100),
      maxVUs: Number(__ENV.MAX_VUS || 400),
    },
  },
  thresholds: { checks: ["rate>0.99"] },
  summaryTrendStats: ["avg", "min", "med", "p(90)", "p(95)", "p(99)", "max"],
};

export function setup() {
  const res = http.post(`${AUTH}/api/auth/token`, JSON.stringify({ username: "gateway", password: __ENV.GATEWAY_PASSWORD || "gateway-demo" }),
    { headers: { "Content-Type": "application/json" } });
  return { token: res.json("accessToken") };
}

const MCC = ["5411", "5812", "5541", "5912", "5942", "4111", "5732", "7995"];

export default function (data) {
  const n = Math.floor(Math.random() * ACCOUNTS);
  const body = {
    accountId: `acc-load-${RUN}-${n}`,
    amountMinor: 200 + Math.floor(Math.random() * 30000),
    currency: "USD",
    merchantId: `m-${n % 50}`,
    merchantName: "Load Test Merchant",
    merchantCategory: MCC[n % MCC.length],
    country: "US",
    deviceId: `dev-${n}`,
    latitude: 40.7 + (n % 10) / 100,
    longitude: -74.0,
    description: "load test",
    occurredAt: new Date().toISOString(),
  };
  const res = http.post(`${API}/api/transactions`, JSON.stringify(body), {
    headers: { "Content-Type": "application/json", Authorization: `Bearer ${data.token}`, "Idempotency-Key": uuidv4() },
  });
  check(res, { "201 created": (r) => r.status === 201 });
}
