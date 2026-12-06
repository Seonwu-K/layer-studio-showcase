import { summarizeCoverage } from "./feature-map.ts";

const { total, covered, uncovered } = summarizeCoverage();

console.log(`기능 맵 자동 검증: ${covered.length} / ${total}`);
console.log("");
console.log("검증됨");
for (const feature of covered) {
  console.log(`  [${feature.role}] ${feature.id} ${feature.name} (${feature.specs.join(", ")})`);
}
console.log("");
console.log("미검증");
for (const feature of uncovered) {
  console.log(`  [${feature.role}] ${feature.id} ${feature.name} (${feature.route})`);
}
