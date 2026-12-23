#!/usr/bin/env node
// Fake data to try the trip planner and road mode on this computer (and on the phone over the local network).
// Creates three demo accounts that are friends, places along the Ceará and Rio Grande do Norte coast, a planned
// trip (Fortaleza → Natal, in 20 days) and a trip that is "on the road" today (Fortaleza → Cumbuco → Lagoinha).
//
//   node deploy/local/seed-demo.mjs                    # creates or refreshes the demo data
//   node deploy/local/seed-demo.mjs --friend jobson    # the demo friends also send a friend request to @jobson
//   node deploy/local/seed-demo.mjs --remove           # deletes the demo accounts and everything they created
//
// Only for local use: talks to http://localhost:8080 through the public API (same rules as the app). The password of
// the demo accounts is generated once and kept in deploy/local/demo-accounts.local.txt (not versioned).
import { execFileSync } from 'node:child_process';
import { randomBytes, createHash } from 'node:crypto';
import { existsSync, readFileSync, writeFileSync, chmodSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const BASE = process.env.TRAVEL_DEMO_URL ?? 'http://localhost:8080';
const HERE = dirname(fileURLToPath(import.meta.url));
const SECRET_FILE = join(HERE, 'demo-accounts.local.txt');
const DOMAIN = 'travel.test'; // reserved for tests: never a real mailbox
const args = process.argv.slice(2);

if (!/^http:\/\/(localhost|127\.0\.0\.1)(:\d+)?$/.test(BASE)) {
  console.error('Este script só roda contra o app local (http://localhost).');
  process.exit(1);
}

const ACCOUNTS = [
  { key: 'main', name: 'Viajante Demo', username: 'demo_viajante' },
  { key: 'bia', name: 'Bia Demo', username: 'demo_bia' },
  { key: 'caio', name: 'Caio Demo', username: 'demo_caio' },
];
const emailOf = (a) => `${a.username.replace('_', '-')}@${DOMAIN}`;

if (args.includes('--remove')) {
  const user = process.env.TRAVEL_DB_USER ?? 'travel';
  const sql = `DELETE FROM users WHERE email LIKE 'demo-%@${DOMAIN}'`;
  const out = execFileSync('docker', ['compose', 'exec', '-T', 'db', 'psql', '-U', user, '-d', 'travel', '-c', sql], { encoding: 'utf8' });
  console.log(`Contas de demonstração apagadas (${out.trim()}).`);
  process.exit(0);
}

const today = new Date();
const day = (offset) => {
  const d = new Date(today.getFullYear(), today.getMonth(), today.getDate() + offset, 12);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
};
/** Stable ids, so running again updates the same places instead of creating copies. */
const idFor = (text) => {
  const h = createHash('sha256').update(`travel-vibe-demo:${text}`).digest('hex');
  return `${h.slice(0, 8)}-${h.slice(8, 12)}-4${h.slice(13, 16)}-a${h.slice(17, 20)}-${h.slice(20, 32)}`;
};

// Friends' places near the two routes. Coordinates are real towns; the places and tips are made up.
const PLACES = {
  bia: [
    { name: 'Pastel da Dona Neném', type: 'RESTAURANT', lat: -4.1335, lon: -38.2418, city: 'Cascavel', rating: 5, order: 'pastel de camarão', avoid: 'fila no domingo', price: 1, ago: 40 },
    { name: 'Mirante do Morro Branco', type: 'ATTRACTION', lat: -4.1632, lon: -38.1205, city: 'Beberibe', rating: 5, best: 'fim de tarde', ago: 40 },
    { name: 'Barraca Chega Mais', type: 'BAR', lat: -4.5262, lon: -37.6905, city: 'Aracati', rating: 4, order: 'peixe frito', price: 2, ago: 39 },
    { name: 'Tapioca da Lagoa', type: 'CAFE', lat: -3.6985, lon: -38.6612, city: 'Caucaia', rating: 4, order: 'tapioca de carne de sol', price: 1, ago: 12 },
    { name: 'Dunas do Cumbuco', type: 'BEACH', lat: -3.6268, lon: -38.7312, city: 'Caucaia', rating: 5, best: 'manhã, antes do vento', ago: 12 },
  ],
  caio: [
    { name: 'Sabor do Sertão', type: 'RESTAURANT', lat: -4.5655, lon: -37.7712, city: 'Aracati', rating: 4, order: 'baião de dois', price: 2, ago: 60 },
    { name: 'Pousada Lua Morena', type: 'HOTEL', lat: -4.5301, lon: -37.6879, city: 'Aracati', rating: 5, other: 'pedir quarto com vista', price: 3, ago: 60 },
    { name: 'Posto Rota do Sol', type: 'OTHER', lat: -4.9512, lon: -37.4218, city: 'Icapuí', rating: 3, avoid: 'banheiro fechado à noite', ago: 59 },
    { name: 'Cajueiro de Pirangi', type: 'PARK', lat: -5.9805, lon: -35.1145, city: 'Parnamirim', rating: 5, best: 'cedo, antes dos ônibus', price: 1, ago: 58 },
    { name: 'Camarão da Pipa', type: 'RESTAURANT', lat: -6.2290, lon: -35.0480, city: 'Tibau do Sul', rating: 5, order: 'camarão na moranga', price: 3, ago: 58 },
    { name: 'Lagoa do Banana', type: 'BEACH', lat: -3.5680, lon: -38.8270, city: 'Caucaia', rating: 4, ago: 20 },
    { name: 'Sorveteria do Icaraí', type: 'CAFE', lat: -3.6890, lon: -38.6080, city: 'Caucaia', rating: 5, order: 'sorvete de tapioca', price: 1, ago: 15 },
    { name: 'Coco gelado da CE-085', type: 'OTHER', lat: -3.6600, lon: -38.6700, city: 'Caucaia', rating: 4, best: 'na volta da praia', price: 1, ago: 15 },
  ],
  main: [
    { name: 'Café do Dragão', type: 'CAFE', lat: -3.7215, lon: -38.5205, city: 'Fortaleza', rating: 4, order: 'café com bolo de milho', ago: 5 },
  ],
};

const TRIPS = [
  {
    name: 'Litoral leste: Fortaleza → Natal', start: 20, end: 22, members: ['bia'],
    stops: [
      { name: 'Saída: Fortaleza', lat: -3.7319, lon: -38.5267, day: 0, note: 'encher o tanque' },
      { name: 'Morro Branco', lat: -4.1600, lon: -38.1190, day: 0 },
      { name: 'Canoa Quebrada', lat: -4.5280, lon: -37.6930, day: 0, note: 'dormir' },
      { name: 'Tibau', lat: -4.8370, lon: -37.2560, day: 1 },
      { name: 'Mossoró', lat: -5.1875, lon: -37.3442, day: 1, note: 'dormir' },
      { name: 'Pipa', lat: -6.2280, lon: -35.0460, day: 2 },
      { name: 'Natal: Ponta Negra', lat: -5.8800, lon: -35.1700, day: 2 },
    ],
  },
  {
    name: 'Hoje: Cumbuco e Lagoinha', start: 0, end: 1, members: ['caio'],
    stops: [
      { name: 'Saída: Fortaleza', lat: -3.7319, lon: -38.5267, day: 0 },
      { name: 'Cumbuco', lat: -3.6260, lon: -38.7290, day: 0, note: 'almoço' },
      { name: 'Lagoinha', lat: -3.3060, lon: -39.2310, day: 1, note: 'dormir' },
    ],
  },
];

class Client {
  constructor() { this.cookies = new Map(); this.token = null; }

  async call(method, path, body) {
    const token = method === 'GET' ? null : this.token ?? (await this.csrf()); // before the cookies: it sets one
    const headers = { accept: 'application/json', cookie: [...this.cookies].map(([k, v]) => `${k}=${v}`).join('; ') };
    if (token) {
      headers['x-xsrf-token'] = token;
      headers['content-type'] = 'application/json';
    }
    const r = await fetch(BASE + path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body), redirect: 'manual' });
    for (const c of r.headers.getSetCookie()) {
      const [pair] = c.split(';');
      const i = pair.indexOf('=');
      this.cookies.set(pair.slice(0, i), pair.slice(i + 1));
    }
    const text = await r.text();
    const data = text ? JSON.parse(text) : null;
    return { status: r.status, data };
  }

  async csrf() {
    this.token = (await this.call('GET', '/api/csrf')).data.token;
    return this.token;
  }

  async must(method, path, body, ok = [200, 201, 202, 204]) {
    const r = await this.call(method, path, body);
    if (!ok.includes(r.status)) throw new Error(`${method} ${path} → ${r.status} ${JSON.stringify(r.data)}`);
    return r.data;
  }
}

function password() {
  if (existsSync(SECRET_FILE)) {
    const line = readFileSync(SECRET_FILE, 'utf8').split('\n').find((l) => l.startsWith('senha: '));
    if (line) return line.slice(7).trim();
  }
  const p = `demo-${randomBytes(9).toString('base64url')}`;
  const lines = [
    '# Contas de demonstração do Travel Vibe (só no app local). Não versionar.',
    `# Criadas por deploy/local/seed-demo.mjs em ${new Date().toISOString()}.`,
    ...ACCOUNTS.map((a) => `usuário: ${a.username}   e-mail: ${emailOf(a)}`),
    `senha: ${p}`,
    '',
  ];
  writeFileSync(SECRET_FILE, lines.join('\n'));
  chmodSync(SECRET_FILE, 0o600);
  return p;
}

async function signIn(account, pass) {
  const c = new Client();
  const signup = await c.call('POST', '/api/auth/signup', { name: account.name, username: account.username, email: emailOf(account), password: pass });
  if (signup.status === 409) {
    await c.csrf();
    const login = await c.call('POST', '/api/auth/login', { login: account.username, password: pass });
    if (login.status !== 200) {
      throw new Error(`A conta ${account.username} já existe com outra senha. Rode com --remove e depois de novo.`);
    }
  } else if (signup.status !== 201) {
    throw new Error(`Cadastro de ${account.username} falhou: ${signup.status} ${JSON.stringify(signup.data)}`);
  }
  await c.csrf(); // the token changes with the new session
  await c.must('PUT', '/api/me/onboarding', {});
  return c;
}

async function befriend(a, b, usernameB) {
  await a.must('POST', '/api/friendships', { login: usernameB });
  const pending = (await b.must('GET', '/api/friendships')).receivedRequests;
  for (const r of pending) await b.must('POST', `/api/friendships/${r.friendshipId}/accept`, {});
}

async function main() {
  const pass = password();
  const clients = {};
  for (const a of ACCOUNTS) clients[a.key] = await signIn(a, pass);
  await befriend(clients.bia, clients.main, 'demo_viajante');
  await befriend(clients.caio, clients.main, 'demo_viajante');

  const placeIds = {};
  for (const [who, list] of Object.entries(PLACES)) {
    for (const p of list) {
      const id = idFor(`${who}:${p.name}`);
      placeIds[p.name] = id;
      await clients[who].must('PUT', `/api/places/${id}`, {
        name: p.name, type: p.type, latitude: p.lat, longitude: p.lon, city: p.city, rating: p.rating,
        comment: 'Lugar de demonstração.', visitedOn: day(-p.ago), updatedAt: new Date().toISOString(),
        tipOrder: p.order ?? null, tipAvoid: p.avoid ?? null, priceLevel: p.price ?? null, bestTime: p.best ?? null,
        otherNotes: p.other ?? null,
      });
    }
  }
  // "Quero ir" of the main account: two of the friends' places.
  for (const name of ['Camarão da Pipa', 'Dunas do Cumbuco']) await clients.main.must('PUT', `/api/saved/${placeIds[name]}`, {});

  const existing = await clients.main.must('GET', '/api/trips');
  for (const t of TRIPS) {
    let trip = existing.find((x) => x.name === t.name && x.mine);
    if (trip) await clients.main.must('PUT', `/api/trips/${trip.id}`, { name: t.name, startedOn: day(t.start), endedOn: day(t.end) });
    else trip = await clients.main.must('POST', '/api/trips', { name: t.name, startedOn: day(t.start), endedOn: day(t.end) });
    for (const m of t.members) await clients.main.must('POST', `/api/trips/${trip.id}/members`, { login: ACCOUNTS.find((a) => a.key === m).username });
    const detail = await clients.main.must('GET', `/api/trips/${trip.id}`);
    for (const s of detail.stops ?? []) await clients.main.must('DELETE', `/api/trips/${trip.id}/stops/${s.id}`);
    for (const s of t.stops) {
      await clients.main.must('POST', `/api/trips/${trip.id}/stops`, {
        name: s.name, latitude: s.lat, longitude: s.lon, day: day(t.start + s.day), note: s.note ?? null,
      });
    }
  }

  const friend = args[args.indexOf('--friend') + 1];
  if (args.includes('--friend') && friend) {
    for (const k of ['bia', 'caio']) await clients[k].must('POST', '/api/friendships', { login: friend });
    console.log(`Pedidos de amizade de demo_bia e demo_caio enviados para ${friend}. Aceite no app, na aba Amigos.`);
  }

  console.log('Dados de demonstração prontos.');
  console.log(`Entre como demo_viajante (senha em ${SECRET_FILE}).`);
  console.log('Viagens: "Litoral leste: Fortaleza → Natal" (planejada) e "Hoje: Cumbuco e Lagoinha" (na estrada).');
  console.log('Para testar em casa: abra a viagem de hoje, toque em Modo estrada e em "Ver uma simulação do trajeto".');
}

main().catch((e) => { console.error(e.message); process.exit(1); });
