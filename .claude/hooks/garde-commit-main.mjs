// Hook PreToolUse (Bash|PowerShell) : refuse un git commit sur main (règle git, CLAUDE.md §7).
// Le hook voit la branche AVANT la commande : une commande qui change de branche puis commite
// est donc refusée, pour être lancée en deux temps (sinon le contrôle serait faux dans un sens ou dans l'autre).
import { readFileSync } from 'node:fs';
import { execFileSync } from 'node:child_process';

const entree = JSON.parse(readFileSync(0, 'utf8'));
const commande = String(entree.tool_input?.command ?? '');
if (!/\bgit\b[^\n;|&]*\bcommit\b/.test(commande)) process.exit(0);

if (/\bgit\b[^\n;|&]*\b(switch|checkout)\b/.test(commande) || /\bgit\s+-C\b/.test(commande)) {
  console.error('Commande refusée : changer de branche (ou de dépôt avec -C) et commiter dans la même commande empêche de contrôler la branche. Faire le changement de branche, puis le commit, en deux commandes.');
  process.exit(2);
}

let branche = '';
try {
  // --show-current fonctionne aussi dans un dépôt sans aucun commit (rev-parse HEAD y échoue).
  branche = execFileSync('git', ['branch', '--show-current'], {
    cwd: entree.cwd || process.cwd(),
    encoding: 'utf8',
    stdio: ['ignore', 'pipe', 'ignore'],
  }).trim();
} catch {
  process.exit(0); // Hors dépôt git : rien à protéger.
}

if (branche === 'main') {
  console.error('Commit refusé sur main : créer une branche par fonctionnalité (CLAUDE.md §7), puis fusionner sur demande.');
  process.exit(2);
}
