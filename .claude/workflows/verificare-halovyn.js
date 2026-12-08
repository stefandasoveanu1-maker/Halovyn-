export const meta = {
  name: 'verificare-halovyn',
  description: 'Verificare completă Halovyn: 5 verificatori în paralel, apoi fiecare problemă confirmată sau respinsă de un sceptic independent',
  whenToUse: 'La fiecare rulare a sarcinii programate, înainte de reparații, ca să nu scape nicio cădere, blocare sau incompatibilitate.',
  phases: [
    { title: 'Căutare', detail: 'redare, interfață, pornire, compatibilitate, texte — în paralel' },
    { title: 'Confirmare', detail: 'un sceptic independent încearcă să respingă fiecare problemă' },
  ],
}

// Folosire: Workflow({ name: 'verificare-halovyn' })
// Opțional: args = { zone: ['redare', 'pornire'], maxProbleme: 12 } ca să verifici doar unele zone.
// Agenții doar citesc. Sesiunea principală repară problemele confirmate, apoi pune agentul
// „revizor-diferenta” să revizuiască diferența înainte de push.

const ZONE = [
  { cheie: 'redare', agent: 'verificator-redare' },
  { cheie: 'interfata', agent: 'verificator-interfata' },
  { cheie: 'pornire', agent: 'verificator-pornire' },
  { cheie: 'compatibilitate', agent: 'verificator-compatibilitate' },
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
          gravitate: { type: 'string', enum: ['cadere', 'blocare', 'stare-gresita', 'resurse', 'text', 'altele'] },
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
  },
  required: ['reala', 'motiv'],
}

const alese = (args && Array.isArray(args.zone) && args.zone.length)
  ? ZONE.filter(z => args.zone.includes(z.cheie))
  : ZONE
const MAX = (args && args.maxProbleme) || 12
const ORDINE = ['cadere', 'blocare', 'stare-gresita', 'resurse', 'text', 'altele']

phase('Căutare')
const gasite = await parallel(alese.map(z => () =>
  agent(
    `Verifică zona „${z.cheie}” a aplicației Halovyn după instrucțiunile tale. Raportează 0–5 probleme reale, confirmate în cod. Lista goală e un răspuns corect dacă nu găsești nimic sigur.`,
    { label: `cauta:${z.cheie}`, phase: 'Căutare', agentType: z.agent, schema: PROBLEME },
  ).then(r => (r ? r.probleme : []).map(p => ({ ...p, zona: z.cheie })))
))

// Aceeași problemă găsită de doi verificatori se confirmă o singură dată.
const vazute = new Set()
const unice = []
for (const p of gasite.filter(Boolean).flat()) {
  const cheie = `${p.fisier}:${Math.round(p.linie / 10)}`
  if (vazute.has(cheie)) continue
  vazute.add(cheie)
  unice.push(p)
}
unice.sort((a, b) => ORDINE.indexOf(a.gravitate) - ORDINE.indexOf(b.gravitate))
const deVerificat = unice.slice(0, MAX)
if (unice.length > MAX) {
  log(`${unice.length - MAX} probleme mai puțin grave nu au fost confirmate acum (limita ${MAX}); rămân pentru rularea următoare.`)
}
log(`${deVerificat.length} probleme de confirmat`)

phase('Confirmare')
const judecate = await parallel(deVerificat.map((p, i) => () =>
  agent(
    `Ești un sceptic independent. Răspunzi în română. Încearcă să RESPINGI această problemă raportată în aplicația Android Halovyn, citind codul real (nu modifica nimic):\n` +
    `Fișier: ${p.fisier}:${p.linie}\nTitlu: ${p.titlu}\nScenariu: ${p.scenariu}\nEfect: ${p.efect}\nReparația propusă: ${p.reparatie}\n\n` +
    `Verifică dacă scenariul chiar se poate produce (gărzi existente, try/catch, verificări de jeton sau SDK_INT, ordinea apelurilor) și dacă reparația e corectă și sigură pe Android 7.0–17, la toți producătorii, pe telefoane și tablete. ` +
    `Dacă nu ești sigur, reala=false. Dacă problema e reală dar reparația e greșită sau incompletă, dă reparatieCorectata.`,
    { label: `confirma:${i + 1}:${p.zona}`, phase: 'Confirmare', schema: VERDICT },
  ).then(v => ({ ...p, verdict: v }))
))

const confirmate = judecate.filter(Boolean).filter(p => p.verdict && p.verdict.reala)
const respinse = judecate.filter(Boolean).filter(p => !p.verdict || !p.verdict.reala)
log(`${confirmate.length} confirmate, ${respinse.length} respinse`)
return {
  confirmate,
  respinse: respinse.map(p => ({ fisier: p.fisier, linie: p.linie, titlu: p.titlu, motiv: p.verdict ? p.verdict.motiv : 'agent oprit' })),
  neverificate: unice.slice(MAX).map(p => ({ fisier: p.fisier, linie: p.linie, titlu: p.titlu })),
}
