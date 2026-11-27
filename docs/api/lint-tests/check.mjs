// Checks that the custom error rules of .spectral.yaml are not vacuous: each one must report the fixture
// lint-tests/violations.yaml. Run: `npm run lint:test` in docs/api.
import { execFileSync } from 'node:child_process';

const expected = [
  'qopt-operation-id-camel-case',
  'qopt-schema-name-pascal-case',
  'qopt-property-camel-case',
  'qopt-path-segment-kebab-case',
  'qopt-path-parameter-id',
  'qopt-enum-upper-snake-case',
  'qopt-time-property-suffix',
  'qopt-tag-lower-case',
  'qopt-error-problem-json',
  'qopt-error-problem-schema',
  'qopt-success-json',
];

let output;
try {
  output = execFileSync('npx', ['spectral', 'lint', 'lint-tests/violations.yaml', '--ruleset', '.spectral.yaml',
    '-f', 'json', '--quiet'], { encoding: 'utf8' });
} catch (error) {
  output = error.stdout; // spectral exits 1 when it reports errors, which is the point here
}
const reported = new Set(JSON.parse(output).map((result) => result.code));
const missing = expected.filter((rule) => !reported.has(rule));
if (missing.length > 0) {
  console.error(`rules that did not report the fixture: ${missing.join(', ')}`);
  process.exit(1);
}
console.log(`all ${expected.length} custom error rules report the fixture`);
