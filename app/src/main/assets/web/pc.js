'use strict';
const m = document.getElementById('m');
const E = s => String(s ?? '').replace(/[&<>"']/g, c => '&#' + c.charCodeAt(0) + ';');
const MESES = ['janeiro', 'fevereiro', 'março', 'abril', 'maio', 'junho', 'julho', 'agosto', 'setembro', 'outubro', 'novembro', 'dezembro'];
const TIPOS = ['Fotos', 'Vídeos', 'PDF', 'Word', 'PowerPoint', 'Excel', 'Áudios', 'Outros'];
const NOMES = { Propaganda: 'Promoções e propaganda', Mensagens: 'Bom dia e mensagens', Pessoas: 'Fotos com pessoas', 'Documentos e recibos': 'Fotos de documentos', Longos: 'Vídeos longos', Curtos: 'Vídeos curtos' };
const tam = b => b >= 1e9 ? (b / 1e9).toFixed(1).replace('.', ',') + ' GB' : b >= 1e6 ? Math.round(b / 1e6) + ' MB' : Math.max(1, Math.round(b / 1e3)) + ' KB';
let l = [], tipo = '', estilo = null, ate = 120;

function entrada(erro = '') {
  m.innerHTML = `<form><h2>Digite o código que aparece no celular</h2><input id="c" maxlength="9" autocomplete="off" autocapitalize="characters" spellcheck="false" aria-label="Código"><p id="erro" role="alert">${E(erro)}</p><button class="az">Entrar</button></form>`;
  const c = document.getElementById('c');
  c.focus();
  m.querySelector('form').onsubmit = async e => {
    e.preventDefault();
    try {
      const r = await fetch('/entrar', { method: 'POST', body: JSON.stringify({ codigo: c.value }) });
      r.ok ? lista() : entrada((await r.json()).erro);
    } catch (x) { entrada('O celular não respondeu. Veja se a tela “Ver no computador” ainda está aberta nele.'); }
  };
}
async function lista() {
  try {
    const r = await fetch('/lista');
    if (!r.ok) return entrada();
    l = await r.json();
  } catch (x) { return entrada('O celular não respondeu.'); }
  tipo = TIPOS.find(t => l.some(o => o.tipo === t)) || '';
  estilo = null;
  desenha();
}
function desenha() {
  if (!l.length) { m.innerHTML = '<p>Ainda não tem nada guardado.</p>'; return; }
  const doTipo = l.filter(o => o.tipo === tipo), estilos = [...new Set(doTipo.map(o => o.estilo))].filter(Boolean);
  const k = doTipo.filter(o => estilo === null || o.estilo === estilo).sort((a, b) => b.ms - a.ms), z = k.reduce((a, o) => a + o.tam, 0);
  const meses = [...new Set(k.map(o => o.mes))].sort().reverse();
  let resta = ate;
  m.innerHTML = `<nav>${TIPOS.filter(t => l.some(o => o.tipo === t)).map(t => `<button data-t="${t}" aria-pressed="${t === tipo}">${t} (${l.filter(o => o.tipo === t).length})</button>`).join('')}</nav>
${estilos.length ? `<nav><button data-e="" aria-pressed="${estilo === null}">Todos</button>${estilos.map(e => `<button data-e="${E(e)}" aria-pressed="${e === estilo}">${E(NOMES[e] || e)}</button>`).join('')}</nav>` : ''}
<nav><a class="b az" href="/tudo.zip?tipo=${encodeURIComponent(tipo)}${estilo === null ? '' : '&estilo=' + encodeURIComponent(estilo)}">Baixar estes ${k.length} (${tam(z)})</a><a class="b" href="/tudo.zip">Baixar tudo (${tam(l.reduce((a, o) => a + o.tam, 0))})</a></nav>
<p>Para baixar um só, clique nele. O botão azul baixa um arquivo .zip com as pastas dentro.</p>` + meses.map(x => {
    const y = k.filter(o => o.mes === x).slice(0, Math.max(0, resta));
    resta -= y.length;
    return y.length ? `<h2>${MESES[+x.slice(5) - 1]} de ${x.slice(0, 4)}</h2><div class="gr">${y.map(o => `<a href="/arquivo?id=${o.id}" title="Baixar">${['Fotos', 'Vídeos', 'PDF'].includes(o.tipo) ? `<img loading="lazy" alt="" src="/miniatura?id=${o.id}">` : `<i>${E(o.tipo)}</i>`}<span>${E(o.nome)}<small>${tam(o.tam)}</small>${o.previa && o.previa.titulo ? `<small><b>${E(o.previa.titulo)}</b><br>${E(o.previa.info)}</small>` : ''}</span></a>`).join('')}</div>` : '';
  }).join('') + (k.length > ate ? '<p><button data-mais="1">Mostrar mais</button></p>' : '');
}
m.addEventListener('click', e => {
  const b = e.target.closest('button');
  if (!b) return;
  if (b.dataset.t) { tipo = b.dataset.t; estilo = null; ate = 120; } else if (b.dataset.e !== undefined) { estilo = b.dataset.e || null; ate = 120; } else if (b.dataset.mais) ate += 120; else return;
  desenha();
});
m.addEventListener('error', e => { if (e.target.tagName === 'IMG') e.target.outerHTML = '<i>sem prévia</i>'; }, true);
lista();
