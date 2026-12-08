// Hook PreToolUse : garde « au mieux » des règles Java de la spécification et de CLAUDE.md.
// - Write|Edit|MultiEdit sur un .java : refuse le contenu qui viole une règle.
// - Bash|PowerShell : refuse toute commande qui écrit dans un .java (le Java s'écrit avec Write/Edit, pour être contrôlé).
// Code de sortie 2 = action refusée ; le message (stderr) est renvoyé à Claude pour qu'il corrige.
import { readFileSync } from 'node:fs';

const entree = JSON.parse(readFileSync(0, 'utf8'));
const outil = entree.tool_name ?? '';
const params = entree.tool_input ?? {};

if (outil === 'Bash' || outil === 'PowerShell') {
  const commande = String(params.command ?? '');
  const ecritJava =
    /(>>?|\btee\b(\s+-a)?)\s*["']?[^\s"'|;&]*\.java\b/.test(commande) ||
    /\bsed\b[^|;&]*\s-i\b[^|;&]*\.java\b/.test(commande) ||
    /\b(Set-Content|Add-Content|Out-File|New-Item)\b[^|;]*\.java\b/i.test(commande);
  if (ecritJava) {
    console.error('Commande refusée : les fichiers .java s\'écrivent avec Write/Edit, pour passer par le contrôle des règles (CLAUDE.md, Outillage).');
    process.exit(2);
  }
  process.exit(0);
}

const chemin = String(params.file_path ?? '').replaceAll('\\', '/');
if (!chemin.endsWith('.java')) process.exit(0);

const contenu = [params.content, params.new_string, ...(params.edits ?? []).map((e) => e.new_string)]
  .filter(Boolean)
  .join('\n');

// Une seule passe de gauche à droite : blocs de texte, chaînes, caractères, puis commentaires.
// Ainsi « "http://x" » n'est pas pris pour un commentaire, et un commentaire ne casse pas une chaîne.
const code = contenu.replace(
  /"""[\s\S]*?"""|"(?:\\.|[^"\\\n])*"|'(?:\\.|[^'\\\n])*'|\/\*[\s\S]*?\*\/|\/\/[^\n]*/g,
  (m) => (m.startsWith('/') ? '' : '""'),
);

const violations = [];

if (/\b(LocalDateTime|LocalDate|LocalTime|Instant|ZonedDateTime|OffsetDateTime)\.now\(\s*\)/.test(code)) {
  violations.push('now() sans Clock : utiliser LocalDateTime.now(clock) avec la Clock injectée (spécification §1, CLAUDE.md §5).');
}
// Littéral flottant : 0.95, .5, 1e-2, 5d, 2f… (une variable double ne peut pas être détectée ici).
if (/new\s+BigDecimal\(\s*-?(\d+\.\d*|\.\d+|\d+(\.\d*)?[eE][-+]?\d+|\d+(\.\d*)?[dDfF])\b/.test(code)) {
  violations.push('new BigDecimal(double) : perte de précision. Utiliser new BigDecimal("0.95") ou BigDecimal.valueOf (CLAUDE.md §5).');
}
if (/^\s*import\s+(static\s+)?(lombok|org\.mapstruct)\b/m.test(code)) {
  violations.push('Lombok et MapStruct sont interdits : DTO en record, mapping manuel (CLAUDE.md §5).');
}
if (chemin.includes('/domain/')) {
  const frameworks = /^(java|javax|jakarta|org\.springframework|org\.hibernate|org\.junit|org\.assertj|org\.mockito|com\.fasterxml)\./;
  const imports = [...code.matchAll(/^\s*import\s+(?:static\s+)?([\w.*]+)/gm)].map((m) => m[1]);
  const interdits = imports.filter((i) => !frameworks.test(i) && /\.(api|service|repository|scheduler|config)(\.|$)/.test(i));
  if (interdits.length) {
    violations.push(`domain ne dépend d'aucun autre package du projet (spécification §2) : ${interdits.join(', ')}.`);
  }
}
if (/\/Calculateur[^/]*\.java$/.test(chemin) && /^\s*import\s+(static\s+)?(org\.springframework|jakarta\.persistence)\b/m.test(code)) {
  violations.push('Les calculateurs sont en Java pur, sans Spring ni JPA (CLAUDE.md §5).');
}

if (violations.length) {
  console.error(`Écriture refusée (${chemin}) :\n- ${violations.join('\n- ')}`);
  process.exit(2);
}
