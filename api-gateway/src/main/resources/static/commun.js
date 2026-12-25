// Shared by arbitre.html and commission.html. Texts from users always go through textContent, never innerHTML.
export const $ = id => document.getElementById(id);

export function el(balise, proprietes = {}, ...enfants) {
  const e = document.createElement(balise);
  for (const [k, v] of Object.entries(proprietes)) {
    if (k in e) e[k] = v; else e.setAttribute(k, v);
  }
  e.append(...enfants.filter(x => x !== null && x !== undefined));
  return e;
}

/** Calls the API through the gateway. A refusal throws the reason given by the service. */
export async function api(methode, chemin, corps) {
  let r;
  try {
    r = await fetch(chemin, { method: methode, headers: corps ? { 'Content-Type': 'application/json' } : {},
      body: corps ? JSON.stringify(corps) : undefined });
  } catch { throw new Error('La gateway ne répond pas. Le projet est-il lancé ?'); }
  const texte = await r.text();
  let json = null;
  try { json = texte ? JSON.parse(texte) : null; } catch { /* not JSON */ }
  if (!r.ok) throw new Error(json?.detail || (r.status === 503 ? 'Service pas encore prêt, réessayer dans un instant.' : `Erreur ${r.status}`));
  return json;
}

/** The people of a match sheet, with the side they play on. */
export async function lireJoueurs(feuille) {
  const inscrits = await api('GET', `/arbitrage/feuilles/${feuille.id}/inscriptions`);
  return inscrits.map(i => ({ ...i, cote: i.equipeId === feuille.equipeDomicileId ? 'domicile' : 'exterieur' }))
    .sort((a, b) => (a.numero ?? 999) - (b.numero ?? 999));
}
export const nomEquipe = (joueurs, cote) => joueurs.find(j => j.cote === cote)?.nomEquipe || (cote === 'domicile' ? 'Domicile' : 'Extérieur');
export const nomJoueur = j => !j ? 'Joueur inconnu' : `${j.numero ? `n° ${j.numero} ` : ''}${j.nom || j.personneId.slice(0, 8)}`;
export const pause = ms => new Promise(ok => setTimeout(ok, ms));
export const options = (select, valeurs, choisi) => select.replaceChildren(...valeurs.map(([value, texte]) =>
  el('option', { value, textContent: texte, selected: value === choisi })));
