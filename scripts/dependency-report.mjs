// Prints a Markdown report of known vulnerabilities and available updates for the given npm projects.
// The projects must be installed (npm ci). Usage: node scripts/dependency-report.mjs . backend frontend
// In GitHub Actions it also sets the outputs "vulnerabilities" and "updates".
import { spawnSync } from 'node:child_process';
import { appendFileSync } from 'node:fs';

/** npm exits with 1 when it finds something, so failures are recognised by the output instead. */
function npm(cwd, args) {
  const { stdout, stderr, error } = spawnSync('npm', [...args, '--json'], {
    cwd,
    encoding: 'utf8',
    maxBuffer: 64 * 1024 * 1024,
  });
  if (error) throw error;
  let result;
  try {
    result = JSON.parse(stdout);
  } catch {
    throw new Error(`npm ${args.join(' ')} failed in ${cwd}: ${stderr || stdout || 'no output'}`);
  }
  if (result.error) throw new Error(`npm ${args.join(' ')} failed in ${cwd}: ${JSON.stringify(result.error)}`);
  return result;
}

function audit(cwd, ...args) {
  const { vulnerabilities } = npm(cwd, ['audit', ...args]);
  if (!vulnerabilities) throw new Error(`npm audit returned no result in ${cwd}`);
  return vulnerabilities;
}

const cell = (text) => String(text).replaceAll('|', '\\|').replaceAll('\n', ' ');
const table = (head, rows) =>
  [head, head.map(() => '---'), ...rows].map((row) => `| ${row.map(cell).join(' | ')} |`).join('\n');

const severities = ['critical', 'high', 'moderate', 'low', 'info'];
const projects = process.argv.slice(2);
if (!projects.length) throw new Error('Name at least one project directory.');

const vulnerable = [];
const inRange = [];
const outOfRange = [];

for (const project of projects) {
  const name = project === '.' ? 'root' : project;
  const production = audit(project, '--omit=dev');
  for (const entry of Object.values(audit(project))) {
    const advisories = entry.via.filter((via) => typeof via === 'object');
    // Packages listed only because they depend on a vulnerable one are covered by that one's row.
    if (!advisories.length) continue;
    vulnerable.push([
      entry.severity,
      `\`${entry.name}\``,
      name,
      production[entry.name] ? 'yes' : 'no',
      entry.fixAvailable ? 'yes' : 'no',
      advisories.map((advisory) => `[${advisory.title}](${advisory.url})`).join('<br>'),
    ]);
  }
  for (const [dependency, { current, wanted, latest }] of Object.entries(npm(project, ['outdated']))) {
    if (!current) throw new Error(`${dependency} is not installed in ${project}; run npm ci first.`);
    if (current !== wanted) inRange.push([`\`${dependency}\``, name, current, wanted]);
    if (wanted !== latest) outOfRange.push([`\`${dependency}\``, name, current, latest]);
  }
}
vulnerable.sort((a, b) => severities.indexOf(a[0]) - severities.indexOf(b[0]));

const updates = inRange.length + outOfRange.length;
const section = (title, rows, head, empty) =>
  `## ${title} (${rows.length})\n\n${rows.length ? table(head, rows) : empty}\n`;

console.log(
  [
    section(
      'Vulnerabilities',
      vulnerable,
      ['Severity', 'Package', 'Project', 'In production', 'Fix available', 'Advisories'],
      'No known vulnerabilities.',
    ),
    section(
      'Updates within the allowed range',
      inRange,
      ['Package', 'Project', 'Installed', 'Available'],
      'Nothing to update.',
    ),
    'Install these with `npm update` in the project directory.\n',
    section(
      'Newer versions outside the allowed range',
      outOfRange,
      ['Package', 'Project', 'Installed', 'Latest'],
      'None.',
    ),
    'These need a change in `package.json` and may contain breaking changes.',
  ].join('\n'),
);

if (process.env.GITHUB_OUTPUT) {
  appendFileSync(process.env.GITHUB_OUTPUT, `vulnerabilities=${vulnerable.length}\nupdates=${updates}\n`);
}
