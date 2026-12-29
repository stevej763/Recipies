// Draws the template in index.html with React. Only the prototype needs this; do not copy it into the app.
const ATTR = { onclick: 'onClick', onchange: 'onChange', onsubmit: 'onSubmit', onpointerdown: 'onPointerDown', onpointermove: 'onPointerMove', onpointerup: 'onPointerUp', onpointercancel: 'onPointerCancel', tabindex: 'tabIndex', inputmode: 'inputMode', autocomplete: 'autoComplete', 'stroke-width': 'strokeWidth', 'stroke-linecap': 'strokeLinecap', 'stroke-linejoin': 'strokeLinejoin' };
const look = (path, scope) => path.split('.').reduce((v, k) => (v == null ? undefined : v[k]), scope);
const fill = (text, scope) => {
  const whole = text.match(/^\s*{{\s*([\w.]+)\s*}}\s*$/);
  return whole ? look(whole[1], scope) : text.replace(/{{\s*([\w.]+)\s*}}/g, (_, p) => look(p, scope) ?? '');
};
const css = (text) => {
  const out = {};
  text.split(';').forEach((d) => {
    const i = d.indexOf(':'); if (i < 0) return;
    const k = d.slice(0, i).trim().replace(/-(\w)/g, (_, c) => c.toUpperCase());
    delete out[k]; out[k] = d.slice(i + 1).trim(); // keep the last declaration last, as CSS does
  });
  return out;
};
const draw = (node, scope, key) => {
  if (node.nodeType === 3) return node.data.trim() || !node.data.includes('\n') ? node.data.replace(/{{\s*([\w.]+)\s*}}/g, (_, p) => look(p, scope) ?? '') : null;
  if (node.nodeType !== 1) return null;
  const tag = node.localName, kids = (s) => [...node.childNodes].map((n, i) => draw(n, s, i));
  if (tag === 'sc-if') return fill(node.getAttribute('value'), scope) ? React.createElement(React.Fragment, { key }, ...kids(scope)) : null;
  if (tag === 'sc-for') return React.createElement(React.Fragment, { key }, ...(fill(node.getAttribute('list'), scope) || []).map((item, i) => React.createElement(React.Fragment, { key: i }, ...kids({ ...scope, [node.getAttribute('as')]: item }))));
  const props = { key };
  for (const a of node.attributes) props[ATTR[a.name] || a.name] = a.name === 'style' ? css(a.value.replace(/{{\s*([\w.]+)\s*}}/g, (_, p) => look(p, scope) ?? '')) : fill(a.value, scope);
  return React.createElement(tag, props, ...kids(scope));
};
class DCLogic extends React.Component {
  render() { const v = this.renderVals(); return React.createElement(React.Fragment, null, ...[...document.getElementById('app').content.childNodes].map((n, i) => draw(n, v, i))); }
}
const start = (App) => {
  const screen = new URLSearchParams(location.search).get('screen') || 'recipes';
  ReactDOM.createRoot(document.getElementById('root')).render(React.createElement(App, { layout: 'auto', start: screen }));
};
