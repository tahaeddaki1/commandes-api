// Hook Stop : si du code, du SQL, de la configuration ou le pom ont changé depuis le dernier passage vert,
// lance tous les tests. Échec = Claude ne peut pas rendre la main ; la fin de la sortie Maven lui est renvoyée
// (CLAUDE.md §7, définition de terminé).
import { readFileSync, writeFileSync, existsSync } from 'node:fs';
import { execFileSync, spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { join } from 'node:path';

const entree = JSON.parse(readFileSync(0, 'utf8') || '{}');
const racine = process.env.CLAUDE_PROJECT_DIR || entree.cwd || process.cwd();
const windows = process.platform === 'win32';
// « .\mvnw.cmd » relatif + cwd : un chemin absolu avec espaces serait coupé par cmd.exe, et un nom nu
// (« mvnw.cmd ») n'est pas cherché dans le dossier courant si NoDefaultCurrentDirectoryInExePath est actif.
const wrapper = windows ? '.\\mvnw.cmd' : './mvnw';
if (!existsSync(join(racine, windows ? 'mvnw.cmd' : 'mvnw'))) process.exit(0); // Pas encore de squelette Maven.

const git = (...args) => {
  try {
    return execFileSync('git', args, { cwd: racine, encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore'] });
  } catch {
    return ''; // Ex. dépôt sans commit : HEAD n'existe pas encore.
  }
};
// -z : chemins non échappés (accents, espaces). ls-files -o : chaque fichier non suivi, pas le dossier parent.
const fichiers = [...git('diff', '--name-only', '-z', 'HEAD').split('\0'), ...git('ls-files', '-o', '--exclude-standard', '-z').split('\0')]
  .filter((f) => /\.(java|sql|properties|ya?ml)$/.test(f) || f.endsWith('pom.xml'));
const modifies = [...new Set(fichiers)].sort();
if (modifies.length === 0) process.exit(0);

// Empreinte du contenu modifié : si les tests sont déjà passés sur ce même contenu, inutile de les relancer.
const empreinte = createHash('sha1');
for (const f of modifies) {
  empreinte.update(f);
  const p = join(racine, f);
  empreinte.update(existsSync(p) ? readFileSync(p) : 'supprimé');
}
const valeur = empreinte.digest('hex');
const fichierEmpreinte = join(racine, '.git', 'claude-tests-verts');
if (existsSync(fichierEmpreinte) && readFileSync(fichierEmpreinte, 'utf8') === valeur) process.exit(0);

const resultat = spawnSync(wrapper, ['-q', 'test'], { cwd: racine, encoding: 'utf8', shell: windows });
if (resultat.status === 0) {
  writeFileSync(fichierEmpreinte, valeur);
  process.exit(0);
}

const fin = `${resultat.stdout ?? ''}${resultat.stderr ?? ''}`.split('\n').slice(-60).join('\n');
if (entree.stop_hook_active) {
  // Deuxième échec d'affilée : on n'enferme pas Claude dans une boucle, on prévient l'utilisateur.
  console.log(JSON.stringify({ systemMessage: 'Les tests échouent toujours : le livrable N’EST PAS validé.' }));
  process.exit(0);
}
console.error(`Tests en échec : corriger avant de rendre le livrable (fichiers modifiés : ${modifies.join(', ')}).\n${fin}`);
process.exit(2);
