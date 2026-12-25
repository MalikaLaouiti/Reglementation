// node --test api-gateway/src/test/js/voix.test.mjs
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { comprendre, decouper } from '../../main/resources/static/voix.js';

const equipe = (cote, nomEquipe, noms) => noms.map((nom, i) => ({ personneId: `${cote}-${i + 1}`, cote, nomEquipe, nom,
  numero: i + 1, surTerrain: i < 11, exclu: false }));
const joueurs = [
  ...equipe('domicile', 'Lions de Byrsa', ['Anis Mabrouk', 'Sami Jlassi', 'Karim Zouari', 'Nader Ferjani', 'Walid Chebbi', 'Hatem Rezgui',
    'Yassine Dridi', 'Tarek Oueslati', 'Bilel Hamdi', 'Rayen Sassi', 'Ilyes Guesmi', 'Mehdi Louati', 'Aymen Karoui']),
  ...equipe('exterieur', 'Aigles du Cap', ['Omar Belaid', 'Firas Mejri', 'Nizar Tlili', 'Hedi Slimani', 'Ziad Ammar', 'Malek Bouzid',
    'Skander Naceur', 'Adem Khelil', 'Wassim Gharbi', 'Seif Marzouki', 'Achref Dahmani', 'Nour Hachem'])];
const lire = t => {
  const r = comprendre(t, joueurs);
  return [r.action, r.code ?? r.typeBut, r.joueur?.personneId, r.minute, r.manque.join()];
};
const nombres = t => decouper(t).filter(m => m.v !== undefined).map(m => m.v);

test('la phrase de la demande, en anglais et en français', () => {
  const attendu = ['SANCTION', 'EXCLUSION', 'domicile-10', 30, ''];
  for (const t of ['Red card, home number 10, 30th minute', 'Carton rouge, domicile numéro 10, 30e minute',
    'carton rouge domicile numéro dix trentième minute', 'carton rouge pour le numéro 10 des Lions à la 30ème minute',
    'Carton rouge Rayen Sassi minute 30', 'carton rouge domicile 10, 30', 'red card home number ten thirtieth minute',
    'un carton rouge pour Sassi à la 30e minute']) assert.deepEqual(lire(t), attendu, t);
});

test('les nombres en toutes lettres', () => {
  for (const [t, v] of [['vingt et un', 21], ['soixante-dix', 70], ['soixante et onze', 71], ['quatre-vingts', 80],
    ['quatre-vingt-dix-sept', 97], ['cent cinq', 105], ['quatre-vingt-dixième', 90], ['quarante-cinquième', 45],
    ['eighty-nine', 89], ['numéro un', 1], ['45+2', 47]]) assert.deepEqual(nombres(t), [v], t);
  assert.deepEqual(nombres('numéro quatre, vingtième minute'), [4, 20], 'the comma separates two numbers');
  assert.deepEqual(nombres('un carton jaune'), [], '"un" is an article here');
});

test('buts, penalty et but contre son camp', () => {
  assert.deepEqual(lire('But extérieur numéro 9, 12e minute'), ['BUT', 'NORMAL', 'exterieur-9', 12, '']);
  assert.deepEqual(lire('But sur penalty, Aigles numéro 10, 55e minute'), ['BUT', 'PENALTY', 'exterieur-10', 55, '']);
  assert.deepEqual(lire('own goal home number 4, 80th minute'), ['BUT', 'CONTRE_SON_CAMP', 'domicile-4', 80, '']);
});

test('remplacement : le joueur sur le terrain sort, dans tous les ordres', () => {
  for (const t of ['Changement domicile, le 12 remplace le 7, 60e minute', 'remplacement domicile 7 remplacé par 12, 60e minute',
    'home substitution number 12 for number 7, 60th minute', 'Louati remplace Dridi à la 60e minute']) {
    const r = comprendre(t, joueurs);
    assert.deepEqual([r.joueur?.numero, r.entrant?.numero, r.cote, r.minute, r.manque], [7, 12, 'domicile', 60, []], t);
  }
});

test('un deuxième carton jaune : 2 n\'est ni un joueur ni une minute', () => {
  assert.deepEqual(lire('deuxième carton jaune, domicile numéro 5, 70e minute'), ['SANCTION', 'AVERTISSEMENT', 'domicile-5', 70, '']);
});

test('le motif est gardé et ne change pas la décision', () => {
  const r = comprendre('Carton jaune, domicile numéro 5, 40e minute, pour avoir empêché un but', joueurs);
  assert.deepEqual([r.action, r.code, r.joueur.numero, r.minute, r.motif], ['SANCTION', 'AVERTISSEMENT', 5, 40, 'avoir empêché un but']);
  const s = comprendre('Carton rouge domicile numéro 5 pour tacle dangereux à la 40e minute', joueurs);
  assert.deepEqual([s.minute, s.motif], [40, 'tacle dangereux']);
  const d = comprendre('carton rouge pour le numéro 10 des Lions, 30e minute, pour avoir frappé le numéro 4', joueurs);
  assert.deepEqual([d.joueur.personneId, d.minute, d.motif], ['domicile-10', 30, 'avoir frappé le numéro 4']);
});

test('ce qui manque est demandé, jamais deviné', () => {
  assert.deepEqual(lire('carton rouge numéro 10, 30e minute'), ['SANCTION', 'EXCLUSION', undefined, 30, 'cote,joueur']);
  assert.deepEqual(lire('carton rouge domicile numéro 10'), ['SANCTION', 'EXCLUSION', 'domicile-10', null, 'minute']);
  assert.deepEqual(lire('carton rouge domicile numéro 77, 30e minute'), ['SANCTION', 'EXCLUSION', undefined, 30, 'joueur']);
  assert.equal(comprendre('il fait beau aujourd\'hui', joueurs).action, null);
});

test('fin de période, temps additionnel, oui et non', () => {
  for (const t of ['mi-temps', 'fin de la première période', 'fin du match', 'half-time']) assert.equal(comprendre(t).action, 'FIN_PERIODE', t);
  assert.equal(comprendre('temps additionnel trois minutes').minutes, 3);
  for (const t of ['oui', 'Confirmer.', 'je confirme', 'yes']) assert.equal(comprendre(t).action, 'CONFIRMER', t);
  for (const t of ['non', 'annuler', 'cancel']) assert.equal(comprendre(t).action, 'ANNULER', t);
});
