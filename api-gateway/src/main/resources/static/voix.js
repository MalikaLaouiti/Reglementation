// Turns a referee's sentence (French or English) into a decision to confirm. No network, no AI: only written rules,
// so the same sentence always gives the same result. It never sends anything; arbitre.html asks for a confirmation.

const simple = t => t.toLowerCase().replaceAll('œ', 'oe').normalize('NFD').replace(/\p{M}/gu, '');

// ---- numbers in words
const PETITS = { zero: 0, un: 1, une: 1, deux: 2, trois: 3, quatre: 4, cinq: 5, six: 6, sept: 7, huit: 8, neuf: 9,
  dix: 10, onze: 11, douze: 12, treize: 13, quatorze: 14, quinze: 15, seize: 16,
  one: 1, two: 2, three: 3, four: 4, five: 5, seven: 7, eight: 8, nine: 9, ten: 10, eleven: 11, twelve: 12,
  thirteen: 13, fourteen: 14, fifteen: 15, sixteen: 16, seventeen: 17, eighteen: 18, nineteen: 19 };
const DIZAINES = { vingt: 20, vingts: 20, trente: 30, quarante: 40, cinquante: 50, soixante: 60,
  twenty: 20, thirty: 30, forty: 40, fifty: 50, sixty: 60, seventy: 70, eighty: 80, ninety: 90 };
const ORDINAUX = { premier: 'un', premiere: 'un', cinquieme: 'cinq', neuvieme: 'neuf', first: 'one', second: 'two',
  third: 'three', fifth: 'five', eighth: 'eight', ninth: 'nine', twelfth: 'twelve' };
const ANNONCE = new Set(['numero', 'number', 'joueur', 'player', 'minute', 'le', 'no']); // "un" is a number after these

function mot(m) { // the number word behind an ordinal
  if (ORDINAUX[m]) return { base: ORDINAUX[m], ordinal: true };
  for (const [fin, remplace] of [['ieme', ''], ['ieme', 'e'], ['tieth', 'ty'], ['th', '']]) {
    if (!m.endsWith(fin)) continue;
    const base = m.slice(0, -fin.length) + remplace;
    if (base in PETITS || base in DIZAINES) return { base, ordinal: true };
  }
  return { base: m, ordinal: false };
}

function lireNombre(mots, i) {
  const a = mot(mots[i]);
  const petit = j => {
    if (j >= mots.length) return null;
    const b = mot(mots[j]);
    if (!(b.base in PETITS)) return null;
    if (b.base === 'dix' && !b.ordinal && j + 1 < mots.length) {
      const c = mot(mots[j + 1]);
      if (['sept', 'huit', 'neuf'].includes(c.base)) return { v: 10 + PETITS[c.base], n: 2, ordinal: c.ordinal };
    }
    return { v: PETITS[b.base], n: 1, ordinal: b.ordinal };
  };
  if (a.base === 'cent' && !a.ordinal) {
    const reste = i + 1 < mots.length ? lireNombre(mots, i + 1) : null;
    return reste && reste.v < 100 ? { v: 100 + reste.v, n: 1 + reste.n, ordinal: reste.ordinal } : { v: 100, n: 1 };
  }
  let v = null, n = 1, ordinal = a.ordinal, max = 9;
  if (a.base === 'quatre' && !a.ordinal && i + 1 < mots.length && mot(mots[i + 1]).base.startsWith('vingt')) {
    v = 80; n = 2; max = 19; ordinal = mot(mots[i + 1]).ordinal;
  } else if (a.base in DIZAINES) {
    v = DIZAINES[a.base];
    if (a.base === 'soixante') max = 19;
  }
  if (v === null) return petit(i);
  if (ordinal) return { v, n, ordinal };
  const et = mots[i + n] === 'et' ? 1 : 0;
  const suite = petit(i + n + et);
  if (suite && suite.v >= 1 && suite.v <= max && (!et || suite.v === 1 || suite.v === 11)) {
    return { v: v + suite.v, n: n + et + suite.n, ordinal: suite.ordinal };
  }
  return { v, n, ordinal };
}

/** Words and numbers: ["carton", "rouge", {v: 10}, {v: 30, ordinal: true}, "minute"]. A comma separates two numbers. */
export function decouper(texte) {
  const mots = simple(texte).replace(/n\s*°/g, ' numero ').replace(/(\d+)\s*(?:\+|plus)\s*(\d+)/g, (_, a, b) => +a + +b)
    .replace(/[^a-z0-9,]+/g, ' ').replace(/,/g, ' , ').trim().split(/\s+/);
  const lus = [];
  for (let i = 0; i < mots.length;) {
    const m = mots[i], chiffres = m.match(/^(\d+)(e|eme|ieme|er|ere|th|st|nd|rd)?$/);
    if (chiffres) { lus.push({ v: +chiffres[1], ordinal: !!chiffres[2] }); i++; continue; }
    const article = ['un', 'une', 'one'].includes(m) && !ANNONCE.has(mots[i - 1]);
    const nombre = article ? null : lireNombre(mots, i);
    if (nombre) { lus.push({ v: nombre.v, ordinal: !!nombre.ordinal }); i += nombre.n; continue; }
    if (m !== ',') lus.push(m);
    i++;
  }
  return lus;
}

const a = (mots, ...choix) => choix.some(c => mots.includes(c));
const singulier = m => m.length > 3 ? m.replace(/s$/, '') : m;

/**
 * joueurs: [{ personneId, cote: 'domicile' | 'exterieur', numero, nom, nomEquipe, surTerrain, exclu }]
 * Result: { action, ... , manque: [fields to complete by hand] }. action is null when nothing was recognised.
 */
export function comprendre(texte, joueurs = []) {
  const phrase = simple(texte).trim();
  const courte = phrase.replace(/[^a-z ]/g, ' ').trim().split(/\s+/);
  if (courte.length <= 3) {
    if (/^(je )?(oui|confirme[rz]?|valide[rz]?|c est bon|ok|yes|confirm)\b/.test(courte.join(' '))) return { action: 'CONFIRMER', manque: [] };
    if (/^(non|annule[rz]?|stop|no|cancel)\b/.test(courte.join(' ')) && courte.length <= 2) return { action: 'ANNULER', manque: [] };
  }

  // The reason comes last ("pour tacle dangereux"): its words must not be read as an order.
  // "pour le numéro 10" or "pour Sassi" names a player, it is not a reason.
  let commande = texte, motif = null;
  const personnes = new Set(joueurs.flatMap(j => simple(`${j.nom || ''} ${j.nomEquipe || ''}`).split(/[^a-z]+/)).filter(m => m.length > 2));
  const designe = t => {
    const [premier] = simple(t).replace(/^(le |la |les |l'|the )/, '').split(/[^a-z0-9]+/);
    return /^\d/.test(premier) || personnes.has(premier)
      || ['numero', 'joueur', 'number', 'player', 'home', 'away', 'domicile', 'exterieur', 'equipe', 'capitaine', 'n'].includes(premier);
  };
  const avecMotif = /carton|card|avertissement|expulsion|exclusion/.test(phrase)
    && [...texte.matchAll(/[\s,]+(?:pour|motif\s*:?|because of|for)\s+/gi)]
      .map(m => [null, texte.slice(0, m.index), texte.slice(m.index + m[0].length)]).find(m => !designe(m[2]));
  if (avecMotif) {
    const minute = avecMotif[2].match(/[\s,]*(?:à la |a la |in the )?\d+\s*(?:e|ème|eme|th)?\s*minute.*$/i);
    motif = (minute ? avecMotif[2].slice(0, minute.index) : avecMotif[2]).replace(/[\s,.]+$/, '');
    commande = avecMotif[1] + (minute ? ', ' + minute[0] : '');
  }

  const lus = decouper(commande);
  const mots = lus.map(m => typeof m === 'string' ? m : '#');
  const suite = ' ' + mots.join(' ') + ' ';
  const r = { action: null, manque: [] };
  if (a(mots, 'rouge', 'red', 'expulsion', 'exclusion')) Object.assign(r, { action: 'SANCTION', code: 'EXCLUSION' });
  else if (a(mots, 'jaune', 'yellow', 'avertissement', 'booking')) Object.assign(r, { action: 'SANCTION', code: 'AVERTISSEMENT' });
  else if (mots.some(m => /^(remplac|replace|substitu)/.test(m)) || a(mots, 'changement', 'sub')) r.action = 'REMPLACEMENT';
  else if (/ temps additionnel | arrets? de jeu | added time | stoppage time | injury time /.test(suite)) r.action = 'TEMPS_ADDITIONNEL';
  else if (/ mi temps | half time | full time | fin (de la |de |du |d )?(#? ?periode|match|temps) | end of /.test(suite)) r.action = 'FIN_PERIODE';
  else if (a(mots, 'but', 'buts', 'goal', 'marque', 'penalty')) {
    r.action = 'BUT';
    r.typeBut = / contre son camp | own goal /.test(suite) ? 'CONTRE_SON_CAMP' : a(mots, 'penalty') ? 'PENALTY' : 'NORMAL';
  } else return r;

  if (r.action === 'FIN_PERIODE') return r;
  const nombres = lus.map((m, i) => ({ ...m, i })).filter(m => 'v' in m)
    .filter(m => !(m.ordinal && ['carton', 'jaune', 'but', 'yellow', 'goal'].includes(mots[m.i + 1]))); // "2e carton jaune"
  if (r.action === 'TEMPS_ADDITIONNEL') {
    r.minutes = nombres[0]?.v ?? null;
    if (r.minutes === null) r.manque.push('minutes');
    return r;
  }

  // ---- minute, then the player numbers in what is left
  const estMinute = i => /^(minutes?|min)$/.test(mots[i] || '');
  const minute = nombres.find(n => estMinute(n.i + 1)) || nombres.find(n => estMinute(n.i - 1)) || nombres.find(n => n.ordinal);
  let numeros = nombres.filter(n => n !== minute);
  const annonce = numeros.filter(n => ['numero', 'number', 'joueur', 'player', 'no'].includes(mots[n.i - 1]));
  r.minute = minute ? minute.v : null;

  // ---- team
  const nomsEquipe = cote => (joueurs.find(j => j.cote === cote)?.nomEquipe || '').split(/\s+/).map(simple).filter(m => m.length > 3).map(singulier);
  const [dom, ext] = [nomsEquipe('domicile'), nomsEquipe('exterieur')], dits = mots.map(singulier);
  const domicile = a(mots, 'domicile', 'home', 'locaux') || dom.some(m => !ext.includes(m) && dits.includes(m));
  const exterieur = a(mots, 'exterieur', 'exterieurs', 'away', 'visiteur', 'visiteurs') || ext.some(m => !dom.includes(m) && dits.includes(m));
  r.cote = domicile === exterieur ? null : domicile ? 'domicile' : 'exterieur';

  // ---- players, by name or by number
  const possibles = joueurs.filter(j => !r.cote || j.cote === r.cote);
  const motsDuNom = j => simple(j.nom || '').split(/[^a-z]+/).filter(m => m.length > 2);
  const nommes = [];
  mots.forEach((m, i) => {
    const trouves = possibles.filter(j => motsDuNom(j).includes(m));
    if (trouves.length === 1 && !nommes.some(n => n.j === trouves[0])) nommes.push({ j: trouves[0], i });
  });
  const parNumero = n => {
    const trouves = possibles.filter(j => j.numero === n.v);
    return trouves.length === 1 ? { j: trouves[0], i: n.i } : null;
  };

  if (r.action === 'REMPLACEMENT') {
    if (!minute && numeros.length === 3) r.minute = numeros.pop().v;
    const cites = [...nommes, ...numeros.map(parNumero).filter(Boolean)]
      .filter((c, i, tous) => tous.findIndex(x => x.j === c.j) === i).sort((x, y) => x.i - y.i).slice(0, 2);
    let [entrant, sortant] = / remplacee? par | replaced by /.test(suite) ? [cites[1], cites[0]] : cites;
    // Who is on the pitch settles the order better than the words do.
    if (entrant && sortant && entrant.j.surTerrain && !sortant.j.surTerrain) [entrant, sortant] = [sortant, entrant];
    if (cites.length === 1 && cites[0].j.surTerrain) [entrant, sortant] = [null, cites[0]];
    r.entrant = entrant?.j ?? null;
    r.joueur = sortant?.j ?? null;
    r.cote ??= r.joueur?.cote ?? r.entrant?.cote ?? null;
    if (!r.entrant) r.manque.push('entrant');
  } else {
    const choisi = nommes[0] || null;
    const numero = annonce[0] || (choisi ? null : numeros[0]);
    if (!minute) { // "carton rouge domicile 10, 30"
      const reste = numeros.filter(n => n !== numero && n.i > (numero?.i ?? choisi?.i ?? -1));
      if (reste.length === 1) r.minute = reste[0].v;
    }
    r.joueur = choisi?.j ?? (numero ? parNumero(numero)?.j : null) ?? null;
    r.numero = r.joueur?.numero ?? numero?.v ?? null;
    r.cote ??= r.joueur?.cote ?? null;
    if (r.action === 'SANCTION') r.motif = motif;
  }
  if (!r.cote) r.manque.push('cote');
  if (!r.joueur) r.manque.push('joueur');
  if (r.minute === null) r.manque.push('minute');
  return r;
}
