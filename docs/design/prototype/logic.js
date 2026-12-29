// Prototype behaviour and SAMPLE data. A reference for wording and interaction, not code to ship.
// Everything is held in memory. renderVals() returns the values that the {{ }} slots in index.html use.
// id: [name, unit, usual shop (null = not bought before), stays in the cupboard]
const ITEMS = {
  thighs: ['chicken thighs', '', 'Morrisons'], gochujang: ['gochujang', 'tbsp', null, 1], soy: ['soy sauce', 'tbsp', 'Aldi', 1], honey: ['honey', 'tbsp', 'Aldi', 1],
  sweetpot: ['sweet potatoes', 'g', 'Aldi'], tender: ['tenderstem broccoli', 'g', 'Tesco'], garlic: ['garlic', 'clove', 'Aldi'], lime: ['lime', '', 'Aldi'],
  tofu: ['firm silken tofu', 'g', 'Tesco'], pork: ['pork mince', 'g', 'Morrisons'], douban: ['doubanjiang', 'tbsp', null, 1], sichuan: ['Sichuan peppercorns', 'tsp', null, 1],
  spring: ['spring onions', '', 'Aldi'], ginger: ['fresh ginger', 'g', 'Aldi'], cornflour: ['cornflour', 'tsp', 'Aldi', 1], salmon: ['salmon fillets', '', 'Aldi'],
  miso: ['white miso', 'tbsp', null, 1], butter: ['butter', 'g', 'Aldi', 1], rice: ['basmati rice', 'g', 'Tesco', 1], rigatoni: ['rigatoni', 'g', 'Aldi', 1],
  nduja: ['’nduja', 'g', null], toms: ['chopped tomatoes', 'tin', 'Aldi', 1], onion: ['onions', '', 'Aldi'], parm: ['Parmesan', 'g', 'Aldi'],
  chickpeas: ['chickpeas', 'tin', 'Aldi', 1], spinach: ['spinach', 'g', 'Aldi'], coconut: ['coconut milk', 'tin', 'Tesco', 1], curry: ['medium curry powder', 'tbsp', 'Tesco', 1],
  leeks: ['leeks', '', 'Aldi'], pots: ['potatoes', 'g', 'Aldi'], stock: ['vegetable stock cubes', '', 'Aldi', 1], cream: ['single cream', 'ml', 'Aldi'],
  lamb: ['lamb mince', 'g', 'Morrisons'], carrots: ['carrots', '', 'Aldi'], peas: ['frozen peas', 'g', 'Aldi', 1], worcs: ['Worcestershire sauce', 'tbsp', 'Tesco', 1],
  sumac: ['sumac', 'tbsp', null, 1], yog: ['Greek yoghurt', 'g', 'Aldi'], flats: ['flatbreads', '', 'Tesco'], lemon: ['lemons', '', 'Aldi'], cuc: ['cucumber', '', 'Aldi'],
  chilli: ['chilli flakes', 'tsp', 'Tesco', 1], paprika: ['smoked paprika', 'tsp', 'Tesco', 1], pepper: ['black peppercorns', 'tsp', 'Aldi', 1], chorizo: ['cooking chorizo', 'g', 'Aldi'], oil: ['olive oil', 'tbsp', 'Aldi', 1],
};
const SHOPS = ['Aldi', 'Tesco', 'Sainsbury’s', 'Asda', 'Morrisons', 'Lidl', 'Waitrose'];
const SEARCH = { Tesco: 'https://www.tesco.com/groceries/en-GB/search?query=', 'Sainsbury’s': 'https://www.sainsburys.co.uk/gol-ui/SearchResults/', Waitrose: 'https://www.waitrose.com/ecom/shop/search?searchTerm=' };
const HARD = {
  gochujang: { what: 'Korean chilli paste. Sweet, salty and fermented.', places: [['Tesco', 'World foods'], ['Sainsbury’s', 'World foods'], ['Waitrose', 'World foods']],
    swaps: [['Chilli flakes, soy and honey', 'For each tablespoon: 1 tsp chilli flakes, 2 tsp soy sauce, 1 tsp honey.', 'Thinner and less deep, but still sweet, salty and hot.', [['chilli', 1], ['soy', 0.67], ['honey', 0.33]]], ['White miso and chilli flakes', 'For each tablespoon: 1 tbsp miso, 1 tsp chilli flakes.', 'Closer to the fermented flavour. Add a little honey.', [['miso', 1], ['chilli', 1]]]] },
  douban: { what: 'Sichuan chilli bean paste. Salty, savoury and hot.', places: [['Waitrose', 'Larger stores, world foods'], ['Tesco', 'Larger stores, world foods']],
    swaps: [['Soy sauce and chilli flakes', 'For each tablespoon: 1 tbsp soy sauce, 1 tsp chilli flakes.', 'Loses the bean flavour. Taste before adding salt.', [['soy', 1], ['chilli', 1]]], ['Gochujang and soy sauce', 'For each tablespoon: 2 tsp gochujang, 1 tsp soy sauce.', 'Sweeter, with a similar thick sauce.', [['gochujang', 0.67], ['soy', 0.33]]]] },
  sichuan: { what: 'A citrusy spice that makes your mouth tingle.', places: [['Sainsbury’s', 'Herbs and spices'], ['Waitrose', 'Herbs and spices'], ['Tesco', 'Larger stores']],
    swaps: [['Black peppercorns', 'Use half as much, freshly crushed. Finish with lemon zest if you have it.', 'Warm and peppery, but no tingle.', [['pepper', 0.5]]]] },
  nduja: { what: 'Soft, spicy Italian pork paste.', places: [['Waitrose', 'Deli and cured meats'], ['Sainsbury’s', 'Deli and cured meats'], ['Tesco', 'Larger stores']],
    swaps: [['Cooking chorizo', 'Use the same weight, chopped very fine.', 'Smokier and milder. It won’t melt into the sauce.', [['chorizo', 1]], 'May contain milk. Check the label.'], ['Smoked paprika, chilli and oil', 'For this recipe: 2 tsp paprika, 1 tsp chilli flakes, 2 tbsp olive oil.', 'Smoky and hot, without the meat.', [['paprika', 0.033], ['chilli', 0.017], ['oil', 0.033]]]] },
  miso: { what: 'Mild, slightly sweet fermented soya paste.', places: [['Tesco', 'World foods'], ['Sainsbury’s', 'World foods'], ['Waitrose', 'World foods']],
    swaps: [['Soy sauce', 'Use half as much, and leave out any other salt.', 'Savoury, but the glaze will be thinner.', [['soy', 0.5]], 'Soy sauce usually contains wheat. Check the label.']] },
  sumac: { what: 'Ground red berry with a sharp, lemony taste.', places: [['Tesco', 'Herbs and spices'], ['Sainsbury’s', 'Herbs and spices'], ['Waitrose', 'Herbs and spices']],
    swaps: [['Lemon zest', 'Zest of 1 lemon for each tablespoon, plus a pinch of salt.', 'Just as sharp, less earthy.', [['lemon', 1]]]] },
};
const RECIPES = [
  { id: 'traybake', name: 'Gochujang chicken traybake', img: 'images/traybake.svg', mins: 50, serves: 4, ings: [['thighs', 8], ['gochujang', 3], ['soy', 2], ['honey', 1], ['garlic', 4], ['sweetpot', 600], ['tender', 200], ['lime', 1]],
    steps: [['Heat the oven to 200°C (180°C fan). Mix the gochujang, soy, honey and crushed garlic.', 'gochujang soy honey garlic'], ['Cut the sweet potatoes into chunks. Toss with the chicken and sauce in a large tray.', 'sweetpot thighs'], ['Roast for 35 minutes, turning once.', ''], ['Add the broccoli and roast for 10 minutes, until the chicken is cooked through.', 'tender'], ['Squeeze over the lime and serve.', 'lime']],
    logs: [{ date: '2 Dec', verdict: 'Favourite', note: 'Cut the sweet potato smaller.', img: 'images/traybake.svg' }, { date: '9 Nov', verdict: 'Good', note: 'A bit salty. Less soy next time.', img: null }] },
  { id: 'mapo', name: 'Mapo tofu', img: 'images/mapo.svg', mins: 30, serves: 2, ings: [['tofu', 400], ['pork', 150], ['douban', 2], ['sichuan', 2], ['garlic', 3], ['ginger', 20], ['soy', 1], ['cornflour', 2], ['spring', 4]],
    steps: [['Toast the Sichuan peppercorns in a dry pan, then crush them.', 'sichuan'], ['Fry the pork until crisp. Add the garlic, ginger and doubanjiang and cook for 2 minutes.', 'pork garlic ginger douban'], ['Add 250 ml water and the soy. Slide in the cubed tofu and simmer for 5 minutes.', 'tofu soy'], ['Mix the cornflour with a little water and stir in to thicken.', 'cornflour'], ['Top with the peppercorns and sliced spring onions.', 'spring']], logs: [] },
  { id: 'curry', name: 'Chickpea and spinach curry', img: 'images/curry.svg', mins: 35, serves: 4, ings: [['chickpeas', 2], ['spinach', 200], ['toms', 1], ['coconut', 1], ['onion', 1], ['garlic', 3], ['ginger', 20], ['curry', 2], ['rice', 300]],
    steps: [['Fry the chopped onion gently for 10 minutes.', 'onion'], ['Add the garlic, ginger and curry powder. Cook for 1 minute.', 'garlic ginger curry'], ['Add the tomatoes, coconut milk and drained chickpeas. Simmer for 15 minutes while the rice cooks.', 'toms coconut chickpeas rice'], ['Stir in the spinach until it wilts.', 'spinach']],
    logs: [{ date: '14 Dec', verdict: 'Good', note: 'Made extra and froze two portions.', img: 'images/curry.svg' }] },
  { id: 'nduja', name: '’Nduja and tomato rigatoni', img: 'images/nduja.svg', mins: 25, serves: 2, ings: [['rigatoni', 200], ['nduja', 60], ['toms', 1], ['onion', 1], ['garlic', 2], ['parm', 30]],
    steps: [['Fry the chopped onion until soft. Add the garlic and ’nduja and let it melt.', 'onion garlic nduja'], ['Add the tomatoes and simmer for 12 minutes.', 'toms'], ['Boil the pasta, then toss it through the sauce with a splash of its water.', 'rigatoni'], ['Serve with the grated Parmesan.', 'parm']], logs: [] },
  { id: 'pie', name: 'Shepherd’s pie', img: 'images/pie.svg', mins: 80, serves: 4, ings: [['lamb', 500], ['pots', 900], ['carrots', 2], ['onion', 1], ['peas', 150], ['worcs', 1], ['stock', 1], ['butter', 50]],
    steps: [['Boil the potatoes until tender, then mash with the butter.', 'pots butter'], ['Brown the lamb. Add the chopped onion and carrots and cook for 10 minutes.', 'lamb onion carrots'], ['Add the Worcestershire sauce, stock cube and 300 ml hot water. Simmer for 20 minutes, then stir in the peas.', 'worcs stock peas'], ['Top with the mash. Bake at 200°C (180°C fan) for 25 minutes until golden.', '']],
    logs: [{ date: '23 Nov', verdict: 'Favourite', note: 'Drain the lamb well.', img: 'images/pie.svg' }] },
  { id: 'salmon', name: 'Miso butter salmon', img: 'images/salmon.svg', mins: 20, serves: 2, ings: [['salmon', 2], ['miso', 2], ['butter', 30], ['honey', 1], ['tender', 200], ['rice', 150]],
    steps: [['Cook the rice. Mix the miso, soft butter and honey.', 'rice miso butter honey'], ['Spread over the salmon and grill for 8 minutes.', 'salmon'], ['Steam the broccoli for 4 minutes and serve.', 'tender']], logs: [] },
  { id: 'soup', name: 'Leek and potato soup', img: 'images/soup.svg', mins: 40, serves: 4, ings: [['leeks', 3], ['pots', 500], ['butter', 40], ['stock', 2], ['cream', 100]],
    steps: [['Soften the sliced leeks in the butter for 10 minutes.', 'leeks butter'], ['Add the diced potatoes, stock cubes and 1 litre of hot water. Simmer for 20 minutes.', 'pots stock'], ['Blend, then stir in the cream.', 'cream']],
    logs: [{ date: '30 Nov', verdict: 'Good', note: 'Freezes well before the cream goes in.', img: null }] },
  { id: 'sumac', name: 'Sumac chicken flatbreads', img: 'images/sumac.svg', mins: 35, serves: 4, ings: [['thighs', 6], ['sumac', 1], ['yog', 150], ['flats', 4], ['onion', 1], ['cuc', 1], ['lemon', 1]],
    steps: [['Slice the chicken from the bone. Toss with the sumac and half the lemon juice.', 'thighs sumac lemon'], ['Fry over a high heat for 10 minutes, until cooked through.', ''], ['Slice the onion and cucumber. Warm the flatbreads.', 'onion cuc flats'], ['Spread with yoghurt, then pile everything on.', 'yog']], logs: [] },
];
const cap = (s) => { if (!s) return ''; const i = s[0] === '’' ? 1 : 0; return s.slice(0, i) + s[i].toUpperCase() + s.slice(i + 1); };
const plural = (n, w) => n + ' ' + w + (n === 1 ? '' : 's');
const and = (a) => a.length < 2 ? a.join('') : a.slice(0, -1).join(', ') + ' and ' + a[a.length - 1];
const fmt = (q, u) => {
  if (q == null) return '';
  if (u === 'g' || u === 'ml') return Math.max(5, Math.round(q / 5) * 5) + u;
  const n = Math.max(0.25, Math.round(q * 4) / 4), w = Math.floor(n), f = { 0.25: '¼', 0.5: '½', 0.75: '¾' }[n - w] || '';
  const s = (w || '') + f;
  return s + (u === 'tin' || u === 'clove' ? ' ' + u + (n > 1 ? 's' : '') : u ? ' ' + u : '');
};

class Component extends DCLogic {
  constructor(props) {
    super(props);
    this.rootRef = (el) => { this.el = el; };
    const st = props.start ?? 'recipes';
    const cup = {}; ['soy', 'honey', 'cornflour', 'butter', 'rice', 'toms', 'stock', 'curry', 'worcs', 'chilli', 'paprika', 'pepper', 'oil'].forEach((k) => { cup[k] = true; });
    this.state = { screen: st === 'find' ? 'recipe' : st === 'review' || st === 'paste' ? 'add' : st, boxes: st === 'mark' ? [{ x: 7, y: 21, w: 41, h: 34 }] : [], drag: null, paste: st === 'paste', pasteText: '', linkFail: st === 'paste', src: null, srcPhoto: null, lines: [], sheet: st === 'find' ? 'gochujang' : null, rid: 'traybake', w: 1280, items: ITEMS, recipes: RECIPES, cup, usual: {}, portions: {}, swaps: {}, list: [], ticked: st === 'list' ? { chickpeas: true } : {}, open: null, shops: SHOPS, at: null, moved: {}, got: st === 'list' ? { chickpeas: 'Aldi' } : {}, pop: null, always: { soy: true, oil: true, pepper: true, stock: true }, editing: null, nTags: '', shopText: '', toastAct: null, filter: 'all', query: '', extra: '', cupText: '', link: '', nName: '', nIng: '', nSteps: '', formErr: '', note: '', verdict: '', photo: null, editLog: 0, step: 1, toast: null };
    this.state.list = [...this.needs('curry'), ...this.needs('mapo')];
    if (st === 'review') Object.assign(this.state, this.example('photo'));
  }
  example(src, srcPhoto) {
    const p = src === 'photo';
    return { src, srcPhoto: srcPhoto || null, screen: 'add', editing: null, nName: 'Halloumi and pepper traybake', nTags: '', formErr: '', nSteps: 'Slice everything and toss with the harissa and oregano.\nRoast at 200°C (180°C fan) for 30 minutes.',
      lines: [['2 blocks halloumi'], ['3 red peppers'], [p ? 'l red onion' : '1 red onion', p], ['2 tins butter beans'], [p ? '2 tbsp harlssa' : '2 tbsp harissa', p], ['½ tsp dried oregano', p]].map(([text, check]) => ({ text, check: !!check })) };
  }
  at(e) { const r = e.currentTarget.getBoundingClientRect(), c = (v) => Math.max(0, Math.min(100, v)); return [c((e.clientX - r.left) / r.width * 100), c((e.clientY - r.top) / r.height * 100)]; }
  sorted(text) {
    const L = text.split('\n').map((x) => x.trim().replace(/^[•*-]\s*/, '')).filter(Boolean), head = (x) => /^(ingredients|method|directions|instructions)\b:?$/i.test(x), name = L.find((x) => !head(x)) || '', ing = [], steps = [];
    let part = null; L.slice(L.indexOf(name) + 1).forEach((x) => { if (head(x)) { part = /^ingr/i.test(x) ? 'i' : 's'; return; } const s = x.replace(/^(step\s*)?\d+[.)]\s*/i, ''); (part === 'i' || (!part && /^[\d¼½¾⅓⅔]/.test(s) && s === x && s.length < 60) ? ing : steps).push(part === 'i' ? x : s); });
    return { src: 'text', srcPhoto: null, screen: 'add', editing: null, nName: name, nTags: '', formErr: '', nSteps: steps.join('\n'), lines: ing.map((t) => ({ text: t, check: false })), pasteText: '', paste: false, linkFail: false };
  }
  componentDidMount() {
    if (this.el && typeof ResizeObserver !== 'undefined') { this.ro = new ResizeObserver(() => { const w = this.el ? this.el.clientWidth : 0; if (w && w !== this.state.w) this.setState({ w }); }); this.ro.observe(this.el); }
  }
  componentWillUnmount() { if (this.ro) this.ro.disconnect(); }
  usualShop(id) { const u = this.state.usual[id]; return u || (this.state.items[id] || [])[2] || null; }
  shop(id) { return this.state.moved[id] || this.usualShop(id); }
  rec(id) { return this.state.recipes.find((r) => r.id === id); }
  scale(r) { return (this.state.portions[r.id] || r.serves) / r.serves; }
  uses(rid) {
    const r = this.rec(rid), k = this.scale(r), sw = this.state.swaps[rid] || {}, out = [];
    r.ings.forEach(([id, q]) => { if (sw[id] != null) HARD[id].swaps[sw[id]][3].forEach(([u, f]) => out.push([u, q * f * k])); else out.push([id, q == null ? null : q * k]); });
    return out;
  }
  needs(rid) { return this.uses(rid).filter(([id]) => !this.state.cup[id]).map(([id, q]) => ({ id, q, rid })); }
  go(screen, extra) { this.setState({ screen, sheet: null, open: null, pop: null, toast: null, ...(extra || {}) }); }
  say(toast, toastAct, toastGo) { return { toast, toastAct: toastAct || null, toastGo: toastGo || null }; }
  addRecipe(rid) {
    const add = this.needs(rid), skip = [...new Set(this.uses(rid).map((x) => x[0]).filter((id) => this.state.cup[id]))].map((id) => this.state.items[id][0]);
    const ticked = { ...this.state.ticked }; add.forEach((a) => delete ticked[a.id]);
    this.setState({ ticked, list: [...this.state.list.filter((x) => x.rid !== rid), ...add], toast: plural(new Set(add.map((a) => a.id)).size, 'thing') + ' added.' + (skip.length ? ' Skipped ' + and(skip) + ', already in your cupboard.' : ''), toastAct: 'Change', toastGo: () => this.setState({ pop: 'choose', rid, toast: null }) });
  }
  setShop(id, name) { this.setState({ moved: { ...this.state.moved, [id]: name }, open: null, ...this.say('Moved to ' + name + '. Tick it off there and it’ll stay under ' + name + '.') }); }
  logNow(rid, more) {
    const log = { date: '28 Dec', verdict: '', note: '', img: null };
    this.setState({ recipes: this.state.recipes.map((x) => x.id === rid ? { ...x, logs: [log, ...x.logs] } : x), editLog: 0, note: '', photo: null, verdict: '', ...more });
  }
  finish(where) {
    const S = this.state, ids = [...new Set(S.list.map((x) => x.id))], got = ids.filter((i) => S.ticked[i]), cup = { ...S.cup }, usual = { ...S.usual };
    got.forEach((i) => { const s = S.got[i] || where; if (s) usual[i] = s; if (S.items[i][3]) cup[i] = true; });
    const kept = got.filter((i) => S.items[i][3]).map((i) => S.items[i][0]), learned = where ? got.filter((i) => !S.got[i]).map((i) => S.items[i][0]) : [];
    this.setState({ cup, usual, ticked: {}, got: {}, moved: {}, pop: null, open: null, list: S.list.filter((x) => !got.includes(x.id)), ...this.say((learned.length ? 'Next time, ' + and(learned) + ' will be under ' + where + '. ' : plural(got.length, 'thing') + ' cleared. ') + (kept.length ? cap(and(kept)) + ' added to your cupboard.' : '')) });
  }
  newItem(text, extra) { const id = 'x' + Date.now() + Math.round(Math.random() * 1e6); extra[id] = [text, '', null]; return id; }
  findItem(text) { const t = text.trim().toLowerCase(); return Object.keys(this.state.items).find((k) => this.state.items[k][0].toLowerCase() === t); }
  renderVals() {
    const S = this.state, set = (o) => this.setState(o), on = (k) => (e) => set({ [k]: e.target.value }), stop = (f) => (e) => { if (e && e.preventDefault) e.preventDefault(); f(); };
    const lp = this.props.layout, L = lp && lp !== 'auto' ? lp : S.w < 700 ? 'phone' : S.w < 1080 ? 'tablet' : 'desktop';
    const ph = L === 'phone', dk = L === 'desktop', full = S.screen === 'signin';
    const ids = [...new Set(S.list.map((x) => x.id))], left = ids.filter((i) => !S.ticked[i]).length;
    const navDef = [['recipes', 'Recipes', 'M4 5h6a2 2 0 0 1 2 2v12a2 2 0 0 0-2-2H4zM20 5h-6a2 2 0 0 0-2 2v12a2 2 0 0 1 2-2h6z', ['recipes', 'recipe', 'add', 'mark', 'log', 'cook']], ['list', dk ? 'Shopping list' : 'List', 'M4 6l1.5 1.5L8 5M4 12l1.5 1.5L8 11M4 18l1.5 1.5L8 17M12 6.5h8M12 12.5h8M12 18.5h8', ['list']], ['cupboard', 'Cupboard', 'M5 3h14v18H5zM12 3v18M9.5 10v3M14.5 10v3', ['cupboard']]];
    const nav = navDef.map(([k, label, d, a]) => { const c = a.includes(S.screen); return { label, d, cur: c ? 'page' : undefined, bg: c ? '#F6E9EE' : 'transparent', fg: c ? '#7D1D3F' : '#5B5D58', count: k === 'list' && left ? left : null, go: () => this.go(k) }; });
    const buyText = (rid) => { const n = new Set(this.needs(rid).map((x) => x.id)).size; return n ? 'Buy ' + plural(n, 'thing') : 'You have it all'; };
    const made = (r) => r.logs.length ? 'Made ' + (r.logs.length === 1 ? 'once' : r.logs.length === 2 ? 'twice' : r.logs.length + ' times') + ', last on ' + r.logs[0].date : 'Not made yet';
    const time = (r) => r.mins ? (r.mins >= 60 ? Math.floor(r.mins / 60) + ' hr' + (r.mins % 60 ? ' ' + (r.mins % 60) + ' min' : '') : r.mins + ' min') : '';
    const q = S.query.trim().toLowerCase();
    const F = { all: () => true, made: (r) => r.logs.length > 0, fresh: (r) => !r.logs.length, few: (r) => new Set(this.needs(r.id).map((x) => x.id)).size <= 4 };
    const cards = S.recipes.filter(F[S.filter]).filter((r) => !q || (r.name + ' ' + (r.tags || '') + ' ' + r.ings.map(([i]) => S.items[i][0]).join(' ')).toLowerCase().includes(q)).map((r) => {
      const o = S.list.some((x) => x.rid === r.id);
      return { name: r.name, img: r.img, meta: [time(r), made(r)].filter(Boolean).join('. '), need: o ? 'On your list' : buyText(r.id), open: () => this.go('recipe', { rid: r.id }), add: () => o ? this.go('list') : this.addRecipe(r.id), addLabel: o ? 'View shopping list' : 'Add ingredients for ' + r.name + ' to shopping list', icon: o ? 'M5 12.5l4.5 4.5L19 7.5' : 'M12 5v14M5 12h14', abg: o ? '#7D1D3F' : '#F6E9EE', afg: o ? '#FFFFFF' : '#7D1D3F' };
    });
    const R = this.rec(S.rid), k = this.scale(R), sw = S.swaps[R.id] || {}, onL = S.list.some((x) => x.rid === R.id), por = S.portions[R.id] || R.serves;
    const line = ([id, qty]) => { const it = S.items[id]; return (fmt(qty == null ? null : qty * k, it[1]) + ' ' + it[0]).trim(); };
    const line0 = ([id, qty]) => (fmt(qty, S.items[id][1]) + ' ' + S.items[id][0]).trim();
    const setPor = (n) => () => { if (n < 1 || n > 12) return; set({ portions: { ...S.portions, [R.id]: n } }); if (onL) setTimeout(() => this.setState({ list: [...this.state.list.filter((x) => x.rid !== R.id), ...this.needs(R.id)] }), 0); };
    const r = {
      name: R.name, img: R.img, meta: [time(R), made(R), R.tags].filter(Boolean).join('. '), serves: 'Serves ' + por, on: onL, notOn: !onL, add: () => this.addRecipe(R.id),
      addText: (() => { const n = new Set(this.needs(R.id).map((x) => x.id)).size; return n ? 'Add ' + plural(n, 'thing') + ' to list' : 'You have everything'; })(),
      steps: R.steps.map(([t]) => ({ t })), noLogs: !R.logs.length, logs: R.logs.map((l, i) => ({ ...l, noImg: !l.img, alt: 'Your photo from ' + l.date, edit: () => this.go('log', { editLog: i, note: l.note, verdict: l.verdict, photo: l.img }) })),
      ings: R.ings.map(([id, qty]) => {
        const it = S.items[id], find = () => set({ sheet: id, toast: null });
        if (sw[id] != null) return { qty: '', name: HARD[id].swaps[sw[id]][0], sub: 'Instead of ' + it[0] + ', this time', status: null, plain: null, hard: true, btn: 'Change', find };
        const c = S.cup[id], s = this.usualShop(id), h = !!HARD[id] && !c;
        return { qty: fmt(qty == null ? null : qty * k, it[1]), name: it[0], sub: h && s ? 'You bought it at ' + s : null, status: c ? 'In cupboard' : null, plain: c || h ? null : s || 'Find it', plainLabel: 'Help me find ' + it[0], hard: h, btn: 'Find or swap', find };
      }),
    };
    const forOnList = (id) => [...new Set(S.list.filter((x) => x.id === id).map((x) => x.rid).filter(Boolean))].map((i) => this.rec(i).name);
    const row = (id) => {
      const it = S.items[id], es = S.list.filter((x) => x.id === id), tot = es.some((e) => e.q == null) ? null : es.reduce((a, e) => a + e.q, 0), s = this.shop(id), done = !!S.ticked[id], names = forOnList(id);
      return { name: cap(it[0]), qty: fmt(tot, it[1]), done, cb: done ? '#7D1D3F' : '#FFFFFF', td: done ? 'line-through' : 'none',
        sub: !s && HARD[id] ? 'Try ' + HARD[id].places.slice(0, 2).map((p) => p[0]).join(' or ') : names.length ? 'For ' + names.join(', ') : 'Added by you',
        open: S.open === id, pickText: s ? 'Move' : 'Set shop', pickLabel: (s ? 'Move ' : 'Set shop for ') + it[0], ask: s ? 'Move it to' : 'Where will you get it?',
        pick: () => set({ open: S.open === id ? null : id }), tick: () => { const got = { ...S.got }; if (done) delete got[id]; else got[id] = S.at || s; set({ ticked: { ...S.ticked, [id]: !done }, got, open: null, toast: null }); },
        shops: S.shops.map((name) => ({ name, bg: name === s ? '#F6E9EE' : '#FFFFFF', set: () => this.setShop(id, name) })), remove: () => set({ list: S.list.filter((x) => x.id !== id), open: null }) };
    };
    const by = {}; ids.forEach((id) => { const s = this.shop(id) || ''; (by[s] = by[s] || []).push(id); });
    const groups = Object.keys(by).sort((a, b) => (a === '' ? 1 : b === '' ? -1 : by[b].length - by[a].length)).map((s) => ({ name: s || 'Not bought before', hbg: s ? 'transparent' : '#F3D3DC', hfg: s ? 'inherit' : '#3A0E1E', hp: s ? '0' : '2px 10px', hint: s ? null : S.at ? 'Tick these off and they’ll be under ' + S.at + ' next time.' : 'When you’ve bought these, the app will remember where.', rows: by[s].map(row) }));
    const sid = S.sheet, h = sid ? HARD[sid] || { what: 'For ' + R.name + '.', places: [], swaps: [] } : null, bought = sid ? this.usualShop(sid) : null;
    const resync = () => { if (onL) setTimeout(() => this.setState({ list: [...this.state.list.filter((x) => x.rid !== R.id), ...this.needs(R.id)] }), 0); };
    const sws = h ? h.swaps.map((w, i) => {
      const cur = sw[sid] === i, miss = w[3].filter(([u]) => !S.cup[u]).map(([u]) => S.items[u][0]);
      return { name: w[0], how: w[1], effect: w[2], allergen: w[4] || null, have: !miss.length, need: miss.length ? 'You’d need ' + and(miss) : null, btn: cur ? 'Go back to ' + S.items[sid][0] : 'Use this instead',
        use: () => { const m = { ...sw }; if (cur) delete m[sid]; else m[sid] = i; set({ swaps: { ...S.swaps, [R.id]: m }, sheet: null, ...this.say(cur ? 'Back to ' + S.items[sid][0] + '.' : 'Swapped for this time. The recipe itself hasn’t changed.') }); resync(); } };
    }) : [];
    const mine = h ? h.places.filter(([n]) => S.shops.includes(n)) : [], A1 = sws.filter((w) => w.have), B1 = sws.filter((w) => !w.have);
    const s = h ? { name: cap(S.items[sid][0]), what: h.what, bought, places: mine.map(([shop, where]) => ({ shop, where })), hasPlaces: mine.length > 0, swapsA: A1, swapsB: B1, hasA: A1.length > 0, hasB: B1.length > 0, links: S.shops.filter((n) => SEARCH[n]).map((n) => ({ name: n, href: SEARCH[n] + encodeURIComponent(S.items[sid][0].replace('’', '')) })) } : {};
    const all = this.uses(R.id), unk = ids.filter((i) => S.ticked[i] && !S.got[i]);
    const st = Math.min(S.step, R.steps.length - 1), last = st === R.steps.length - 1;
    const chip = (o) => ({ on: o, bg: o ? '#7D1D3F' : '#FFFFFF', fg: o ? '#FFFFFF' : '#1C1C1A', bd: o ? '#7D1D3F' : '#85877F' });
    return {
      rootRef: this.rootRef, rootDir: ph ? 'column' : 'row', rootH: this.props.fh ? this.props.fh + 'px' : '100vh', showSide: !ph && !full, showTabs: ph && !full, isDesktop: dk, notPhone: !ph, isPhone: ph, homeTitle: ph ? 'Recipes' : 'What are you cooking?', cntPos: dk ? 'static' : 'absolute',
      sideW: dk ? '224px' : '104px', navDir: dk ? 'row' : 'column', navGap: dk ? '12px' : '3px', navFs: dk ? '16px' : '14px', countMl: dk ? 'auto' : '0', pad: ph ? '18px 16px 28px' : dk ? '32px 40px 48px' : '28px 28px 40px', nav,
      h1: ph ? '36px' : '48px', h1big: ph ? '38px' : dk ? '56px' : '44px', gridCols: ph ? 'minmax(0, 1fr)' : dk ? 'repeat(auto-fill, minmax(270px, 1fr))' : 'repeat(3, minmax(0, 1fr))', gridGap: ph ? '14px' : '28px', cardDir: ph ? 'row' : 'column', imgW: ph ? '112px' : '100%', imgH: ph ? '112px' : dk ? '230px' : '150px', cardLine: ph ? '1px solid #E0E0DC' : '0', cardPad: ph ? '6px 52px 14px 16px' : '14px 56px 14px 0',
      heroMax: ph ? '100%' : '460px', heroH: ph ? '250px' : dk ? '330px' : '230px', listCols: ph ? '1' : '2', cupCols: ph ? 'minmax(0, 1fr)' : 'repeat(2, minmax(0, 1fr))',
      sheetAlign: ph ? 'flex-end' : 'stretch', sheetW: ph ? '100%' : '440px', sheetMax: ph ? '88%' : '100%', sheetR: ph ? '0' : '0', cookPad: ph ? '16px' : '28px 48px 40px', cookFs: ph ? '32px' : '48px', toastB: ph && !full ? '86px' : '24px',
      isRecipes: S.screen === 'recipes', isRecipe: S.screen === 'recipe', isList: S.screen === 'list', isCupboard: S.screen === 'cupboard', isAdd: S.screen === 'add', isLog: S.screen === 'log', isCook: S.screen === 'cook', isSettings: S.screen === 'settings', setCur: S.screen === 'settings' ? 'page' : undefined, goSettings: () => this.go('settings'), isSignin: full,
      goRecipes: () => this.go('recipes'), goAdd: () => this.go('add', { src: null, paste: false, linkFail: false, boxes: [], editing: null, nName: '', nIng: '', nSteps: '', nTags: '', formErr: '' }), editRecipe: () => this.go('add', { src: null, editing: R.id, nName: R.name, nIng: R.ings.map(line0).join('\n'), nSteps: R.steps.map((x) => x[0]).join('\n'), nTags: R.tags || '', formErr: '' }), formTitle: S.src ? 'Check the recipe' : S.editing ? 'Edit recipe' : 'Add a recipe', isNew: !S.editing && !S.src, isReview: !!S.src, notReview: !S.src, srcPhoto: S.src === 'photo' || S.src === 'ai' ? S.srcPhoto : null, srcPage: (S.src === 'photo' || S.src === 'ai') && !S.srcPhoto,
      reviewText: S.src === 'text' ? 'Sorted from the text you pasted. Check that each line landed in the right place.' : S.src === 'ai' ? 'Read by AI. Check it against your photo before you save.' : S.src !== 'photo' ? 'Filled in from the web page. Check it over before you save.' : (() => { const n = S.lines.filter((l) => l.check).length; return n ? 'Text from photos can have mistakes. ' + plural(n, 'line') + ' to check against your photo.' : 'All lines checked.'; })(),
      lines: S.lines.map((l, i) => { const put = (o) => set({ lines: S.lines.map((x, k) => k === i ? { ...x, ...o } : x) }); return { ...l, label: 'Ingredient ' + (i + 1), rmLabel: 'Remove ' + (l.text || 'line'), bg: l.check ? '#F3D3DC' : 'transparent', fg: l.check ? '#3A0E1E' : 'inherit', pad: l.check ? '8px 8px 2px' : '0', edit: (e) => put({ text: e.target.value }), ok: () => put({ check: false }), remove: () => set({ lines: S.lines.filter((x, k) => k !== i) }) }; }),
      addLine: () => set({ lines: [...S.lines, { text: '', check: false }] }), nTags: S.nTags, onTags: on('nTags'), madeThis: () => { this.logNow(R.id, this.say('Saved for today.', 'Add a photo', () => this.go('log'))); }, goList: () => this.go('list'), backToRecipe: () => this.go('recipe'), signOut: () => this.go('signin'), signIn: stop(() => this.go('recipes')),
      query: S.query, onQuery: on('query'), filters: [['all', 'All'], ['made', 'Made'], ['fresh', 'Not made'], ['few', 'Few to buy']].map(([key, label]) => ({ label, ...chip(S.filter === key), pick: () => set({ filter: key }) })), cards, noCards: !cards.length,
      r, less: setPor(por - 1), more: setPor(por + 1), startCook: () => this.go('cook', { step: 0 }),
      cookOf: 'Step ' + (st + 1) + ' of ' + R.steps.length, cookText: R.steps[st][0], cookIngs: R.steps[st][1].split(' ').filter(Boolean).map((id) => sw[id] != null ? HARD[id].swaps[sw[id]][0] + ' (instead of ' + S.items[id][0] + ')' : line(R.ings.find((g) => g[0] === id))).join(', '),
      nextText: last ? 'Finish' : 'Next step', prevStep: () => st ? set({ step: st - 1 }) : this.go('recipe'), nextStep: () => last ? this.logNow(R.id, { screen: 'log', toast: null }) : set({ step: st + 1 }),
      listMeta: ids.length ? plural(left, 'thing') + ' left' : 'Nothing to buy', anyTicked: ids.some((i) => S.ticked[i]), listEmpty: !ids.length, groups, extra: S.extra, onExtra: on('extra'),
      addExtra: stop(() => { const t = S.extra.trim(); if (!t) return; const ex = {}, id = this.findItem(t) || this.newItem(t, ex); set({ items: { ...S.items, ...ex }, list: [...S.list, { id, q: null, rid: null }], extra: '' }); }),
      finishShop: () => unk.length ? set({ pop: 'where', toast: null }) : this.finish(null),
      listFull: ids.length > 0, atWrap: ph ? 'nowrap' : 'wrap', atShops: S.shops.map((n) => ({ label: n, ...chip(S.at === n), pick: () => set({ at: S.at === n ? null : n }) })),
      pop: S.pop, closePop: () => set({ pop: null }), popTitle: S.pop === 'where' ? 'Where did you get ' + (unk.length === 1 ? 'this?' : 'these?') : 'What to buy', popChoose: S.pop === 'choose', popWhere: S.pop === 'where', popAlign: ph ? 'flex-end' : 'center', popW: ph ? '100%' : '460px', popR: ph ? '0' : '16px',
      choices: S.pop === 'choose' ? all.map(([id, q0]) => { const o = S.list.some((x) => x.id === id && x.rid === R.id); return { on: o, cb: o ? '#7D1D3F' : '#FFFFFF', label: (fmt(q0, S.items[id][1]) + ' ' + S.items[id][0]).trim(), sub: S.cup[id] ? 'In your cupboard' : '', flip: () => set({ list: o ? S.list.filter((x) => !(x.id === id && x.rid === R.id)) : [...S.list, { id, q: q0, rid: R.id }] }) }; }) : [],
      whereText: cap(and(unk.map((i) => S.items[i][0]))) + '. They’ll be under that shop next time.', whereShops: S.shops.map((name) => ({ name, pick: () => this.finish(name) })), skipWhere: () => this.finish(null),
      askIdeas: () => set({ sheet: null, ...this.say('In the real app this asks AI, and labels the answers “AI suggestion, not checked”.') }),
      myShops: S.shops.map((name, i) => ({ name, upLabel: 'Move ' + name + ' up', rmLabel: 'Remove ' + name, up: () => { if (!i) return; const n = [...S.shops]; n.splice(i, 1); n.splice(i - 1, 0, name); set({ shops: n }); }, remove: () => set({ shops: S.shops.filter((x) => x !== name) }) })),
      shopText: S.shopText, onShop: on('shopText'), addShop: stop(() => { const n = S.shopText.trim(); if (n && !S.shops.includes(n)) set({ shops: [...S.shops, n], shopText: '' }); }),
      cups: Object.keys(S.cup).filter((i) => S.cup[i]).sort((a, b) => S.items[a][0].localeCompare(S.items[b][0])).map((id) => ({ name: cap(S.items[id][0]), outLabel: 'Run out of ' + S.items[id][0], always: !!S.always[id], fill: S.always[id] ? 'currentColor' : 'none', starLabel: 'Always have ' + S.items[id][0], toggle: () => set({ always: { ...S.always, [id]: !S.always[id] } }), out: () => set({ cup: { ...S.cup, [id]: false }, list: [...S.list, { id, q: null, rid: null }], ...this.say(cap(S.items[id][0]) + ' moved to your shopping list.') }) })),
      cupText: S.cupText, onCup: on('cupText'), addCup: stop(() => { const t = S.cupText.trim(); if (!t) return; const ex = {}, id = this.findItem(t) || this.newItem(t, ex); set({ items: { ...S.items, ...ex }, cup: { ...S.cup, [id]: true }, cupText: '' }); }),
      link: S.link, onLink: on('link'), nName: S.nName, onName: on('nName'), nIng: S.nIng, onIng: on('nIng'), nSteps: S.nSteps, onSteps: on('nSteps'), formErr: S.formErr,
      importLink: stop(() => /\w\.\w/.test(S.link) ? set({ ...this.example('link'), toast: null }) : set({ linkFail: true, paste: true })),
      importPhoto: (e) => { const f = e.target.files && e.target.files[0]; if (!f) return; const rd = new FileReader(); rd.onload = () => this.go('mark', { boxes: [], srcPhoto: rd.result }); rd.readAsDataURL(f); },
      linkFail: S.linkFail, paste: S.paste, togglePaste: () => set({ paste: !S.paste, linkFail: false }), pasteText: S.pasteText, onPaste: on('pasteText'), sortPaste: stop(() => { if (S.pasteText.trim()) set(this.sorted(S.pasteText)); }),
      canAi: S.src === 'photo', tryAi: () => set({ src: 'ai', lines: this.example('link').lines, ...this.say('Example only. The real app sends the photo to AI when you press this.') }),
      isMark: S.screen === 'mark', srcPhotoM: S.srcPhoto, srcPageM: !S.srcPhoto, markTitle: ['Mark the ingredients', 'Now mark the method', 'Ready to read'][S.boxes.length], markHelp: ['Drag a box round the ingredients list.', 'Drag a box round the method, or read the ingredients on their own.', 'Check that both boxes cover all the text.'][S.boxes.length],
      boxes: [...S.boxes, ...(S.drag ? [S.drag] : [])].map((x, i) => ({ l: x.x + '%', t: x.y + '%', w: x.w + '%', h: x.h + '%', lt: x.y + x.h > 90 ? 'calc(100% - 26px)' : '100%', label: i ? 'Method' : 'Ingredients', c: i ? '#1C1C1A' : '#7D1D3F', tc: '#FFFFFF', f: i ? 'rgba(28, 28, 26, 0.08)' : 'rgba(125, 29, 63, 0.10)' })),
      boxStart: (e) => { if (S.boxes.length > 1) return; const p = this.at(e); try { e.currentTarget.setPointerCapture(e.pointerId); } catch (err) {} this.from = p; set({ drag: { x: p[0], y: p[1], w: 0, h: 0 } }); },
      boxMove: (e) => { if (!this.from) return; const p = this.at(e), o = this.from; set({ drag: { x: Math.min(p[0], o[0]), y: Math.min(p[1], o[1]), w: Math.abs(p[0] - o[0]), h: Math.abs(p[1] - o[1]) } }); },
      boxEnd: () => { const d = this.state.drag; this.from = null; set(d && d.w > 4 && d.h > 3 ? { boxes: [...S.boxes, d], drag: null } : { drag: null }); },
      canRead: S.boxes.length > 0, anyBox: S.boxes.length > 0, noBox: !S.boxes.length, readText: S.boxes.length > 1 ? 'Read the recipe' : 'Read just the ingredients', redo: () => set({ boxes: S.boxes.slice(0, -1) }),
      readIt: () => set({ ...this.example('photo', S.srcPhoto), ...(S.boxes.length === 1 ? { nSteps: '' } : {}), ...(S.srcPhoto ? this.say('This prototype shows example text, not your photo’s.') : { toast: null }) }),
      saveRecipe: stop(() => { const lines = (S.src ? S.lines.map((l) => l.text) : S.nIng.split('\n')).map((x) => x.trim()).filter(Boolean), steps = S.nSteps.split('\n').map((x) => x.trim()).filter(Boolean); if (!S.nName.trim()) { set({ formErr: 'Add a name.' }); return; } const ex = {}, old = S.editing ? this.rec(S.editing) : null, ings = lines.map((t) => (old && old.ings.find((g) => line0(g) === t)) || [this.findItem(t) || this.newItem(t, ex), null]), id = old ? old.id : 'r' + Date.now(), body = { name: S.nName.trim(), tags: S.nTags.trim(), ings, steps: (steps.length ? steps : ['No method yet.']).map((t) => (old && old.steps.find((x) => x[0] === t)) || [t, '']) }; set({ items: { ...S.items, ...ex }, recipes: old ? S.recipes.map((x) => x.id === id ? { ...x, ...body } : x) : [{ id, img: 'images/plain.svg', serves: 4, logs: [], ...body }, ...S.recipes], rid: id, screen: 'recipe', nName: '', nIng: '', nSteps: '', link: '', src: null, formErr: '', ...this.say('Recipe saved.') }); }),
      photo: S.photo, noPhoto: !S.photo, photoText: S.photo ? 'Change photo' : 'Add a photo', onPhoto: (e) => { const f = e.target.files && e.target.files[0]; if (!f) return; const rd = new FileReader(); rd.onload = () => this.setState({ photo: rd.result }); rd.readAsDataURL(f); },
      verdicts: ['Not again', 'Good', 'Favourite'].map((label) => ({ label, ...chip(S.verdict === label), pick: () => set({ verdict: label }) })), note: S.note, onNote: on('note'),
      logDate: (R.logs[S.editLog || 0] || { date: '28 Dec' }).date,
      saveLog: stop(() => set({ recipes: S.recipes.map((x) => x.id === R.id ? { ...x, img: S.photo && !(S.editLog > 0) ? S.photo : x.img, logs: x.logs.map((l, i) => i === (S.editLog || 0) ? { ...l, verdict: S.verdict, note: S.note, img: S.photo } : l) } : x), screen: 'recipe', ...this.say('Saved.') })),
      sheet: !!h, s, closeSheet: () => set({ sheet: null }), toast: S.toast, toastAct: S.toastAct, toastGo: S.toastGo || (() => {}), closeToast: () => set({ toast: null }),
    };
  }
}
