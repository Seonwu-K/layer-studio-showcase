import assert from "node:assert/strict";
import { existsSync, readdirSync } from "node:fs";
import path from "node:path";
import test from "node:test";
import { featureMap } from "./feature-map.ts";

const frontendRoot = path.resolve(import.meta.dirname, "..");
const appRoot = path.join(frontendRoot, "app");

function routeToPageFile(route: string) {
  return path.join(appRoot, ...route.split("/").filter(Boolean), "page.tsx");
}

function listSpecFiles(directory: string): string[] {
  return readdirSync(directory, { withFileTypes: true }).flatMap((entry) => {
    const entryPath = path.join(directory, entry.name);
    if (entry.isDirectory()) {
      return listSpecFiles(entryPath);
    }
    if (!entry.name.endsWith(".spec.ts")) {
      return [];
    }
    return [path.relative(frontendRoot, entryPath).split(path.sep).join("/")];
  });
}

test("기능 ID는 중복되지 않는다", () => {
  const ids = featureMap.map((feature) => feature.id);
  assert.deepEqual(ids, [...new Set(ids)]);
});

test("기능 맵에 적힌 스펙 파일이 실제로 존재한다", () => {
  const missing = featureMap.flatMap((feature) =>
    feature.specs
      .filter((spec) => !existsSync(path.join(frontendRoot, spec)))
      .map((spec) => `${feature.id} -> ${spec}`)
  );
  assert.deepEqual(missing, []);
});

test("기능 맵의 라우트가 실제 페이지로 존재한다", () => {
  const missing = featureMap
    .filter((feature) => !existsSync(routeToPageFile(feature.route)))
    .map((feature) => `${feature.id} -> ${feature.route}`);
  assert.deepEqual(missing, []);
});

test("모든 E2E 스펙은 기능 맵의 기능 하나 이상에 연결된다", () => {
  const referenced = new Set(featureMap.flatMap((feature) => feature.specs));
  const orphans = listSpecFiles(path.join(frontendRoot, "e2e")).filter((spec) => !referenced.has(spec));
  assert.deepEqual(orphans, []);
});
