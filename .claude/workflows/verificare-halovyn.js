export const meta = {
  name: 'verificare-halovyn',
  description: 'Verificare Halovyn cu consum minim: 2 verificatori pe rulare, prin rotație (toate cele 9 zone în 6 rulări), fără sceptici; sesiunea principală verifică singură problemele în cod',
  whenToUse: 'Doar când proprietarul cere explicit o verificare cu agenți. Rulările obișnuite (și cea de seară) nu-l pornesc: verificarea pe zone o face sesiunea principală, fără agenți (ci/sarcina-programata.md).',
  phases: [
    { title: 'Căutare', detail: 'redare, interfață, pornire, compatibilitate, texte, date, performanță, vizualizator, teste și CI — în paralel' },
    { title: 'Confirmare', detail: 'un sceptic pe grupul de probleme al fiecărei zone; problemele grave primesc un al doilea sceptic independent' },
  ],
}

// Folosire (doar la cererea explicită a proprietarului; implicit, rulările de seară nu pornesc agenți): Workflow({ name: 'verificare-halovyn', args: { runda: <ziua din an>, ramase: [...] } })
//   → rulează doar 2 zone, alese prin rotație după `runda`, și NICIUN sceptic. Problemele găsite și cele rămase
//     le verifică sesiunea principală direct în cod (oricum le citește ca să le repare).
// Mod complet (doar când proprietarul îl cere): args.sceptici = true și/sau args.zone = [...] sau args.toate = true.
// Opțional: args = { zone: ['redare', 'pornire'], maxProbleme: 16, ramase: [ ...probleme rămase de data trecută ], dublu: false }
// dublu: false = nici problemele grave nu primesc al doilea sceptic (când limita e aproape).
// Agenții doar citesc. Sesiunea principală repară problemele confirmate, verifică ea însăși problemele
// „disputate” și „neverificate”, apoi pune agentul „revizor-diferenta” să revizuiască diferența înainte de push.
//
// Consum mic (cerut de proprietar): înainte, 2 sceptici pe FIECARE problemă ajungeau la ~41 de agenți pe rulare.
// Acum un sceptic judecă toate problemele unei zone dintr-o dată (scenariul ȘI reparația), iar problemele grave
// (cădere, blocare, pierdere de date) primesc un al doilea sceptic independent, tot pe grup. Tipic: 9 + 3–8 agenți.
//
// Precizie:
// - problemele grave: „confirmată” = ambii sceptici o găsesc reală; „disputată” = doar unul;
// - celelalte: „confirmată” = scepticul o găsește reală, altfel „respinsă” (cu motiv);
// - sesiunea principală verifică ea însăși în cod problemele „disputate” și „neverificate”;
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

const VERDICTE = {
  type: 'object',
  properties: {
    verdicte: {
      type: 'array',
      items: {
        type: 'object',
        properties: {
          nr: { type: 'integer' },
          reala: { type: 'boolean' },
          motiv: { type: 'string' },
          reparatieCorectata: { type: 'string' },
          alteLocuri: { type: 'array', items: { type: 'string' } },
        },
        required: ['nr', 'reala', 'motiv'],
      },
    },
  },
  required: ['verdicte'],
}

const UNGHI =
  'Pentru FIECARE problemă: (1) SCENARIUL — urmărește pas cu pas, în codul real, dacă se poate produce: gărzi existente, try/catch, ' +
  'jetoane de generație, verificări SDK_INT, ordinea apelurilor pe firul principal și pe firele de fundal; dacă un singur pas e imposibil, ' +
  'problema nu e reală. (2) REPARAȚIA — dacă e reală, verifică dacă reparația e corectă, completă și sigură pe Android 7.0–17, la toți ' +
  'producătorii, pe telefoane și tablete (fără regresii, fără lucru nou pe firul principal, fără condiții care recunosc emulatorul); ' +
  'caută cu grep aceeași greșeală și pune în alteLocuri fiecare loc (fișier:linie).'

// Consum minim: implicit 2 zone pe rulare, prin rotație; redarea și pornirea (cele mai importante) apar mai des.
const ROTATIE = [
  ['redare', 'pornire'], ['compatibilitate', 'interfata'], ['date', 'performanta'],
  ['redare', 'vizualizator'], ['pornire', 'teste-ci'], ['texte', 'compatibilitate'],
]
const runda = (args && Number.isInteger(args.runda)) ? args.runda : 0
const alese = (args && Array.isArray(args.zone) && args.zone.length)
  ? ZONE.filter(z => args.zone.includes(z.cheie))
  : (args && args.toate) ? ZONE
  : ZONE.filter(z => ROTATIE[((runda % ROTATIE.length) + ROTATIE.length) % ROTATIE.length].includes(z.cheie))
const SCEPTICI = !!(args && args.sceptici)
log(`Zone verificate acum: ${alese.map(z => z.cheie).join(', ')}; sceptici: ${SCEPTICI ? 'da' : 'nu (verifică sesiunea principală)'}`)
const MAX = (args && args.maxProbleme) || 16
const DUBLU = !(args && args.dublu === false)
const ORDINE = ['cadere', 'blocare', 'pierdere-date', 'stare-gresita', 'resurse', 'text', 'altele']
const GRAVE = ['cadere', 'blocare', 'pierdere-date']
const ramase = (args && Array.isArray(args.ramase)) ? args.ramase : []

phase('Căutare')
const gasite = await parallel(alese.map(z => () =>
  agent(
    `Verifică zona „${z.cheie}” a aplicației Halovyn după instrucțiunile tale. Raportează 0–3 probleme reale, confirmate în cod, cele mai grave întâi. Lista goală e un răspuns corect dacă nu găsești nimic sigur.`,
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
const deVerificat = unice.slice(0, MAX).map((p, i) => ({ ...p, nr: i + 1 }))
if (unice.length > MAX) {
  log(`${unice.length - MAX} probleme mai puțin grave nu au fost judecate acum (limita ${MAX}); rămân pentru rularea următoare.`)
}

if (!SCEPTICI) {
  const neverificate = [...deVerificat, ...unice.slice(MAX)].map(p => { const q = { ...p, motivNeverificat: 'de verificat de sesiunea principală' }; delete q.nr; return q })
  log(`${neverificate.length} probleme de verificat direct în cod de sesiunea principală (fără sceptici, consum minim)`)
  return { confirmate: [], disputate: [], respinse: [], neverificate, zoneOprite }
}

// Grupuri: toate problemele unei zone la un singur sceptic (cel mult 6 pe grup, ca să rămână atent).
const grupuri = []
const peZone = {}
for (const p of deVerificat) (peZone[p.zona] = peZone[p.zona] || []).push(p)
for (const lista of Object.values(peZone)) {
  for (let i = 0; i < lista.length; i += 6) grupuri.push(lista.slice(i, i + 6))
}
const grave = deVerificat.filter(p => GRAVE.includes(p.gravitate))
const runde = grupuri.map((g, i) => ({ eticheta: `confirma:${g[0].zona}:${i + 1}`, probleme: g }))
if (DUBLU && grave.length) {
  for (let i = 0; i < grave.length; i += 6) runde.push({ eticheta: `confirma:grave:${i / 6 + 1}`, probleme: grave.slice(i, i + 6), alDoilea: true })
}
log(`${deVerificat.length} probleme de judecat în ${runde.length} sceptici (${grave.length} grave cu al doilea sceptic: ${DUBLU ? 'da' : 'nu'})`)

const descriere = p =>
  `#${p.nr} — ${p.fisier}:${p.linie}\nTitlu: ${p.titlu}\nScenariu: ${p.scenariu}\nEfect: ${p.efect}\nReparația propusă: ${p.reparatie}\n` +
  (p.alteLocuri && p.alteLocuri.length ? `Alte locuri raportate: ${p.alteLocuri.join('; ')}\n` : '')

phase('Confirmare')
const raspunsuri = await parallel(runde.map(r => () =>
  agent(
    `Ești un sceptic independent${r.alDoilea ? ' (al doilea, pentru problemele grave)' : ''}. Răspunzi în română. Încearcă să RESPINGI fiecare problemă de mai jos raportată în aplicația Android Halovyn, citind codul real (nu modifica nimic).\n\n` +
    r.probleme.map(descriere).join('\n') +
    `\n${UNGHI}\n\nDă un verdict pentru fiecare problemă, cu numărul ei (nr). Dacă nu ești sigur, reala=false și spune exact ce nu ai putut confirma. Dacă problema e reală, dar reparația e greșită sau incompletă, dă reparatieCorectata.`,
    { label: r.eticheta, phase: 'Confirmare', schema: VERDICTE },
  ).then(v => v ? { runda: r, verdicte: v.verdicte || [] } : null)
))

// Voturile fiecărei probleme: din grupul ei și, pentru cele grave, de la al doilea sceptic.
const voturi = {}
runde.forEach((r, i) => {
  const rasp = raspunsuri[i]
  for (const p of r.probleme) {
    voturi[p.nr] = voturi[p.nr] || []
    const v = rasp ? rasp.verdicte.find(x => x.nr === p.nr) : null
    voturi[p.nr].push(v || null)
  }
})

const confirmate = []
const disputate = []
const respinse = []
const neverificate = unice.slice(MAX).map(p => ({ ...p, motivNeverificat: 'limita de probleme' }))
for (const p of deVerificat) {
  const lista = voturi[p.nr] || []
  const date = lista.filter(Boolean)
  const da = date.filter(v => v.reala)
  const rezultat = {
    ...p,
    alteLocuri: Array.from(new Set([...(p.alteLocuri || []), ...date.flatMap(v => v.alteLocuri || [])])),
    motive: date.map(v => v.motiv),
    reparatieCorectata: date.map(v => v.reparatieCorectata).filter(Boolean).join(' | ') || undefined,
  }
  delete rezultat.nr
  if (date.length < lista.length || !lista.length) {
    // Un sceptic a fost oprit (limită, eroare): nu decidem pe jumătate de judecată.
    if (da.length && da.length === date.length) disputate.push({ ...rezultat, motivDisputa: 'un sceptic a fost oprit, celălalt o confirmă' })
    else neverificate.push({ ...rezultat, motivNeverificat: 'sceptic oprit' })
  } else if (da.length === lista.length) {
    confirmate.push(rezultat)
  } else if (da.length > 0) {
    disputate.push({ ...rezultat, motivDisputa: 'scepticii nu sunt de acord' })
  } else {
    respinse.push({ fisier: p.fisier, linie: p.linie, titlu: p.titlu, motive: rezultat.motive })
  }
}

log(`${confirmate.length} confirmate, ${disputate.length} disputate, ${respinse.length} respinse, ${neverificate.length} neverificate`)
return { confirmate, disputate, respinse, neverificate, zoneOprite }
