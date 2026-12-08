export const meta = {
  name: 'verificare-halovyn',
  description: 'Verificare completă Halovyn: 9 verificatori în paralel, apoi fiecare problemă judecată de 2 sceptici independenți (codul și reparația), fără să se piardă nimic',
  whenToUse: 'La fiecare rulare a sarcinii programate, înainte de reparații, ca să nu scape nicio cădere, blocare, pierdere de date sau incompatibilitate.',
  phases: [
    { title: 'Căutare', detail: 'redare, interfață, pornire, compatibilitate, texte, date, performanță, vizualizator, teste și CI — în paralel' },
    { title: 'Confirmare', detail: 'doi sceptici independenți pe fiecare problemă: unul pe scenariu, unul pe reparație și pe celelalte locuri' },
  ],
}

// Folosire: Workflow({ name: 'verificare-halovyn' })
// Opțional: args = { zone: ['redare', 'pornire'], maxProbleme: 16, ramase: [ ...probleme rămase de data trecută ] }
// Agenții doar citesc. Sesiunea principală repară problemele confirmate, verifică ea însăși problemele
// „disputate” și „neverificate”, apoi pune agentul „revizor-diferenta” să revizuiască diferența înainte de push.
//
// Precizie:
// - fiecare problemă e judecată de DOI sceptici independenți, cu unghiuri diferite;
// - „confirmată” = amândoi o găsesc reală; „disputată” = doar unul (sesiunea principală decide citind codul);
// - un agent oprit (limită de folosire, eroare) NU înseamnă „respinsă”: problema rămâne „neverificată”
//   și se reia la rularea următoare (args.ramase), nu se pierde.

const ZONE = [
  { cheie: 'redare', agent: 'verificator-redare' },
  { cheie: 'pornire', agent: 'verificator-pornire' },
  { cheie: 'compatibilitate', agent: 'verificator-compatibilitate' },
  { cheie: 'interfata', agent: 'verificator-interfata' },
  { cheie: 'date', agent: 'verificator-date' },
  { cheie: 'performanta', agent: 'verificator-performanta' },
  { cheie: 'vizualizator', agent: 'verificator-vizualizator' },
  { cheie: 'teste-ci', agent: 'verificator-teste-ci' },
  { cheie: 'texte', agent: 'verificator-texte' },
]

const PROBLEME = {
  type: 'object',
  properties: {
    probleme: {
      type: 'array',
      items: {
        type: 'object',
        properties: {
          fisier: { type: 'string' },
          linie: { type: 'integer' },
          titlu: { type: 'string' },
          scenariu: { type: 'string' },
          efect: { type: 'string' },
          reparatie: { type: 'string' },
          alteLocuri: { type: 'array', items: { type: 'string' } },
          gravitate: { type: 'string', enum: ['cadere', 'blocare', 'pierdere-date', 'stare-gresita', 'resurse', 'text', 'altele'] },
        },
        required: ['fisier', 'linie', 'titlu', 'scenariu', 'efect', 'reparatie', 'gravitate'],
      },
    },
  },
  required: ['probleme'],
}

const VERDICT = {
  type: 'object',
  properties: {
    reala: { type: 'boolean' },
    motiv: { type: 'string' },
    reparatieCorectata: { type: 'string' },
    alteLocuri: { type: 'array', items: { type: 'string' } },
  },
  required: ['reala', 'motiv'],
}

const UNGHIURI = [
  {
    cheie: 'scenariu',
    text: 'Unghiul tău: SCENARIUL. Urmărește pas cu pas, în codul real, dacă scenariul chiar se poate produce: gărzi existente, try/catch, jetoane de generație, verificări SDK_INT, ordinea apelurilor pe firul principal și pe firele de fundal. Dacă un singur pas din scenariu e imposibil, problema nu e reală.',
  },
  {
    cheie: 'reparatie',
    text: 'Unghiul tău: REPARAȚIA. Presupunând că scenariul e posibil, verifică dacă reparația propusă e corectă, completă și sigură pe Android 7.0–17, la toți producătorii, pe telefoane și tablete (fără regresii în redare, notificare, pornire, rotire, fără lucru nou pe firul principal, fără condiții care recunosc emulatorul). Caută cu grep aceeași greșeală în tot codul și pune în alteLocuri fiecare loc (fișier:linie) care trebuie reparat în același PR.',
  },
]

const alese = (args && Array.isArray(args.zone) && args.zone.length)
  ? ZONE.filter(z => args.zone.includes(z.cheie))
  : ZONE
const MAX = (args && args.maxProbleme) || 16
const ORDINE = ['cadere', 'blocare', 'pierdere-date', 'stare-gresita', 'resurse', 'text', 'altele']
const ramase = (args && Array.isArray(args.ramase)) ? args.ramase : []

phase('Căutare')
const gasite = await parallel(alese.map(z => () =>
  agent(
    `Verifică zona „${z.cheie}” a aplicației Halovyn după instrucțiunile tale. Raportează 0–5 probleme reale, confirmate în cod, cele mai grave întâi. Lista goală e un răspuns corect dacă nu găsești nimic sigur.`,
    { label: `cauta:${z.cheie}`, phase: 'Căutare', agentType: z.agent, schema: PROBLEME },
  ).then(r => r ? r.probleme.map(p => ({ ...p, zona: z.cheie })) : null)
))
const zoneOprite = alese.filter((z, i) => gasite[i] === null).map(z => z.cheie)
if (zoneOprite.length) {
  log(`Zone neverificate (agent oprit): ${zoneOprite.join(', ')}. Rămân pentru rularea următoare.`)
}

// Aceeași problemă găsită de doi verificatori (sau rămasă de data trecută) se judecă o singură dată.
const vazute = new Set()
const unice = []
for (const p of [...ramase, ...gasite.filter(Boolean).flat()]) {
  const cheie = `${p.fisier}:${Math.round((p.linie || 0) / 10)}`
  if (vazute.has(cheie)) continue
  vazute.add(cheie)
  unice.push({ ...p, zona: p.zona || 'ramasa' })
}
unice.sort((a, b) => ORDINE.indexOf(a.gravitate) - ORDINE.indexOf(b.gravitate))
const deVerificat = unice.slice(0, MAX)
if (unice.length > MAX) {
  log(`${unice.length - MAX} probleme mai puțin grave nu au fost judecate acum (limita ${MAX}); rămân pentru rularea următoare.`)
}
log(`${deVerificat.length} probleme de judecat, fiecare de 2 sceptici`)

phase('Confirmare')
const judecate = await parallel(deVerificat.map((p, i) => () =>
  parallel(UNGHIURI.map(u => () =>
    agent(
      `Ești un sceptic independent. Răspunzi în română. Încearcă să RESPINGI această problemă raportată în aplicația Android Halovyn, citind codul real (nu modifica nimic):\n` +
      `Fișier: ${p.fisier}:${p.linie}\nTitlu: ${p.titlu}\nScenariu: ${p.scenariu}\nEfect: ${p.efect}\nReparația propusă: ${p.reparatie}\n` +
      (p.alteLocuri && p.alteLocuri.length ? `Alte locuri raportate: ${p.alteLocuri.join('; ')}\n` : '') +
      `\n${u.text}\n\nDacă nu ești sigur, reala=false și spune exact ce nu ai putut confirma. Dacă problema e reală, dar reparația e greșită sau incompletă, dă reparatieCorectata.`,
      { label: `confirma:${i + 1}:${p.zona}:${u.cheie}`, phase: 'Confirmare', schema: VERDICT },
    )
  )).then(voturi => ({ ...p, voturi }))
))

const confirmate = []
const disputate = []
const respinse = []
const neverificate = unice.slice(MAX).map(p => ({ ...p, motivNeverificat: 'limita de probleme' }))
for (const p of judecate) {
  if (!p) continue
  const voturi = p.voturi || []
  const date = voturi.filter(Boolean)
  const da = date.filter(v => v.reala)
  const locuri = Array.from(new Set([...(p.alteLocuri || []), ...date.flatMap(v => v.alteLocuri || [])]))
  const rezultat = {
    ...p,
    alteLocuri: locuri,
    motive: date.map(v => v.motiv),
    reparatieCorectata: date.map(v => v.reparatieCorectata).filter(Boolean).join(' | ') || undefined,
  }
  delete rezultat.voturi
  if (date.length < UNGHIURI.length) {
    // Un sceptic a fost oprit (limită, eroare): nu decidem pe jumătate de judecată.
    if (da.length === date.length && da.length > 0) disputate.push({ ...rezultat, motivDisputa: 'un sceptic a fost oprit, celălalt o confirmă' })
    else neverificate.push({ ...rezultat, motivNeverificat: 'sceptic oprit' })
  } else if (da.length === UNGHIURI.length) {
    confirmate.push(rezultat)
  } else if (da.length > 0) {
    disputate.push({ ...rezultat, motivDisputa: 'scepticii nu sunt de acord' })
  } else {
    respinse.push({ fisier: p.fisier, linie: p.linie, titlu: p.titlu, motive: rezultat.motive })
  }
}
// Probleme pentru care nici judecata n-a pornit (thunk oprit).
deVerificat.forEach((p, i) => { if (!judecate[i]) neverificate.push({ ...p, motivNeverificat: 'agent oprit' }) })

log(`${confirmate.length} confirmate, ${disputate.length} disputate, ${respinse.length} respinse, ${neverificate.length} neverificate`)
return { confirmate, disputate, respinse, neverificate, zoneOprite }
