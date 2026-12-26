'use strict';
// ---------- conversa com o app ----------
let vez = 0;
const esperando = {};
const chama = (metodo, args = {}) => new Promise((sim, nao) => {
  esperando[++vez] = [sim, nao];
  Nativo.chama(vez, metodo, JSON.stringify(args));
});
function resposta(id, certo, valor) {
  const p = esperando[id];
  delete esperando[id];
  if (p) certo ? p[0](valor) : p[1](valor);
}

// ---------- desenho ----------
const E = s => String(s ?? '').replace(/[&<>"']/g, c => '&#' + c.charCodeAt(0) + ';');
const ico = d => `<svg width="32" height="32" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.3" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${d}</svg>`;
const I = {
  lixo: ico('<path d="M3 6h18M9 6V3h6v3M5 6l1 15h12l1-15M10 11v6M14 11v6"/>'),
  nuvem: ico('<path d="M7 18a5 5 0 1 1 1-9.9A6 6 0 0 1 19.5 10 4 4 0 0 1 18 18"/><path d="M12.5 21v-8M9.5 16l3-3 3 3"/>'),
  fica: ico('<rect x="6" y="2" width="12" height="20" rx="3"/><path d="M11 18h2"/>'),
  volta: ico('<path d="M15 5l-7 7 7 7"/>'),
  ver: ico('<path d="M2 12s4-7 10-7 10 7 10 7-4 7-10 7S2 12 2 12z"/><circle cx="12" cy="12" r="3"/>'),
  pasta: ico('<path d="M3 6h7l2 3h9v10H3z"/>'),
  pen: ico('<rect x="6" y="9" width="12" height="13" rx="2"/><path d="M8 9V2h8v7M11 5v1M13 5v1"/>'),
  pc: ico('<rect x="2" y="4" width="20" height="13" rx="2"/><path d="M8 21h8M12 17v4"/>'),
  qr: ico('<path d="M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h3v3M21 14v7h-7"/>'),
  aju: ico('<path d="M4 7h9M19 7h1M4 17h1M11 17h9"/><circle cx="16" cy="7" r="3"/><circle cx="8" cy="17" r="3"/>'),
  ok: ico('<path d="M4 12l6 6L20 6"/>'),
  leva: ico('<path d="M12 3v12M7 10l5 5 5-5M4 20h16"/>'),
  manda: ico('<path d="M21 3L3 11l7 3 3 7zM10 14L21 3"/>'),
};
const CORES = { Fotos: ['#4f90bf', 'Foto'], 'Vídeos': ['#c23d3a', '▶'], PDF: ['#b23a2e', 'PDF'], Word: ['#2b5fa8', 'W'], PowerPoint: ['#b84d22', 'P'], Excel: ['#2c7a4b', 'X'], 'Áudios': ['#7a559f', '♪'], Outros: ['#5d6f7d', '…'] };
const selo = tipo => `<span class="sel" style="background:${(CORES[tipo] || CORES.Outros)[0]}">${(CORES[tipo] || CORES.Outros)[1]}</span>`;
const temImagem = o => ['Fotos', 'Vídeos', 'PDF'].includes(o.tipo);
const onde = o => o.chegou ? 'nuvem' : 'aqui';
const foto = o => `<span class="foto">${temImagem(o) ? `<img loading="lazy" alt="" src="mini/${onde(o)}/${o.id}" data-tipo="${o.tipo}">` : selo(o.tipo)}</span>`;
// arquivo sem imagem (estragado ou com senha): mostra o selo do tipo no lugar
document.addEventListener('error', e => { if (e.target.tagName === 'IMG' && e.target.dataset.tipo) e.target.outerHTML = selo(e.target.dataset.tipo); }, true);

const bt = (acao, dentro, classe = '', mais = '') => `<button data-a="${E(acao)}" class="${classe}" ${mais}>${dentro}</button>`;
const grande = (acao, icone, titulo, sub, classe = '', mais = '') => bt(acao, `${icone}<span>${titulo}${sub ? `<small>${sub}</small>` : ''}</span>`, 'g ' + classe, mais);
const topo = titulo => `<header class="topo">${bt('voltar', I.volta + 'Voltar', 'volta')}<b>${titulo}</b></header>`;
const corpo = (h, classe = '') => `<div class="corpo ${classe}">${h}</div>`;
const n = (q, um = 'arquivo', varios = um + 's') => q.toLocaleString('pt-BR') + ' ' + (q === 1 ? um : varios);
const tamanho = b => b >= 1e9 ? (b / 1e9).toFixed(1).replace('.', ',') + ' GB' : b >= 1e6 ? Math.round(b / 1e6) + ' MB' : Math.max(1, Math.round(b / 1e3)) + ' KB';
const MESES = ['janeiro', 'fevereiro', 'março', 'abril', 'maio', 'junho', 'julho', 'agosto', 'setembro', 'outubro', 'novembro', 'dezembro'];
const nomeMes = m => { const s = MESES[+m.slice(5) - 1] + ' de ' + m.slice(0, 4); return s[0].toUpperCase() + s.slice(1); };
const quando = ms => {
  if (!ms) return '';
  const d = new Date(ms), h = d.toLocaleTimeString('pt-BR', { hour: '2-digit', minute: '2-digit' }), hoje = new Date().toDateString(), ontem = new Date(Date.now() - 864e5).toDateString();
  return (d.toDateString() === hoje ? 'hoje' : d.toDateString() === ontem ? 'ontem' : d.toLocaleDateString('pt-BR')) + ', ' + h;
};
const previa = o => {
  const p = o.previa;
  if (!p || !(p.titulo || p.texto || p.info)) return '';
  if (o.tipo === 'Vídeos') return `<small>Duração: ${E(p.info)}</small>`;
  return `<span class="previa">${p.titulo ? `<b>${E(p.titulo)}</b>` : ''}<i class="m">${E(p.info)}</i>${E(p.texto)}</span>`;
};

const GRUPOS = {
  Repetidas: ['Repetidas', 'Iguais a outra que você já tem'], Mensagens: ['Bom dia e mensagens', 'Imagens com recadinhos'], Propaganda: ['Promoções e propaganda', 'Ofertas e fotos de produtos'],
  'Vídeos longos': ['Vídeos longos', 'Mais de 3 minutos. Ocupam muito espaço'], 'Vídeos curtos': ['Vídeos curtos', 'Até 3 minutos'], 'Documentos e recibos': ['Fotos de documentos', 'Recibos, bilhetes e papéis'],
  PDF: ['PDF', 'Documentos'], Word: ['Word', 'Textos'], PowerPoint: ['PowerPoint', 'Apresentações'], Excel: ['Excel', 'Planilhas'], 'Fotos de câmera': ['Fotos de câmera', 'As que você tirou'], Pessoas: ['Fotos com pessoas', 'Que você recebeu'], 'Outras fotos': ['Outras fotos', 'Lugares, coisas e bichos'], 'Áudios': ['Áudios', ''], Outros: ['Outros arquivos', ''], Separando: ['Ainda separando', 'O app está olhando estas. Volte daqui a pouco'],
};
const ESTILOS = ['Mensagens', 'Propaganda', 'Pessoas', 'Documentos e recibos', 'Fotos de câmera', 'Outras fotos'];
const nomeEstilo = e => ({ Propaganda: 'Promoções e propaganda', Mensagens: 'Bom dia e mensagens', Pessoas: 'Fotos com pessoas', 'Documentos e recibos': 'Fotos de documentos', Longos: 'Vídeos longos', Curtos: 'Vídeos curtos' })[e] || e;
const ASSUNTOS = ['Aula', 'Festas', 'Pessoas', 'Praia', 'Passeios', 'Animais', 'Comida', 'Plantas'];

// ---------- estado da tela ----------
let S = null;              // o que o app informou
let pilha = [{ v: 'inicio' }]; // caminho das telas, para o botão Voltar
let folha = null;          // pergunta aberta por cima
let grupos = [], tudo = false, nuvem = [], semNuvem = '', lugares = null, qr = null, pc = null, amigos = [];
let marcados = new Set();
const T = () => pilha[pilha.length - 1];
const vai = (v, mais) => { pilha.push({ v, ...mais }); desenha(true); };
const inicio = () => { pilha = [{ v: 'inicio' }]; };
const volta = () => {
  if (folha) { const f = folha; folha = null; f.ok(null); }
  else if (pilha.length > 1) {
    const saiu = pilha.pop();
    if (T().v === 'grupos') { lidos = 0; mudou(); }
    if (saiu.v === 'qr') chama('fechaConvite').catch(() => {});
  } else return false;
  desenha(true);
  return true;
};
function voltar() { return volta(); } // o botão Voltar do celular

let relogio;
const avisa = t => {
  const a = document.getElementById('aviso');
  a.textContent = t;
  a.className = 'sim';
  clearTimeout(relogio);
  relogio = setTimeout(() => { a.className = ''; }, 2500 + t.length * 45);
};

// ---------- primeiras telas: uma pergunta por vez ----------
const boasVindas = () => corpo(`<img class="logo" src="logo.jpg" alt="Nuvem da Tia Ruth"><h1>Qual é este celular?</h1><div class="pilha">
${grande('modo:usa', I.fica, 'É o que eu uso', 'Recebe minhas fotos e mensagens', 'am')}
${grande('modo:guarda', I.nuvem, 'É o que vai guardar', 'Fica em casa, na tomada', 'az')}</div>`, 'centro');
const passo = (i, de, titulo, texto, botoes) => corpo(`<img class="logo" src="logo.jpg" alt=""><p class="passo">Passo ${i} de ${de}</p><h1>${titulo}</h1>${texto}<div class="pilha">${botoes}</div>`, 'centro');

const preparo = () => {
  if (!S.modo) return boasVindas();
  const usa = S.modo === 'usa', de = usa ? 2 : 4;
  if (!S.acesso) return passo(1, de, 'Deixe o app ver os arquivos', `<p>Vai abrir uma tela do celular. Nela, <b>ligue a chavinha</b> e depois volte para cá.</p>`, grande('permite:arquivos', I.ok, 'Abrir essa tela', '', 'az'));
  if (usa) {
    if (!S.pareado) return passo(2, 2, 'Juntar os dois celulares', '<p>Pegue o <b>outro celular</b>. Nele, toque em <b>Conectar um celular</b>. Vai aparecer um quadradinho. Aponte este celular para ele.</p>', grande('leQr', I.qr, 'Apontar a câmera', '', 'az'));
    return '';
  }
  if (!S.pasta) {
    if (!lugares) { chama('lugares').then(l => { lugares = l; desenha(); }); return corpo('<p>Só um instante…</p>', 'centro'); }
    const cartao = lugares.some(l => l.cartao);
    return passo(2, 4, 'Onde guardar?', cartao ? '<p>Achei o cartão de memória.</p>' : '<p>Não achei cartão de memória neste celular. Se você tem um, coloque agora e toque em <b>Procurar de novo</b>.</p>',
      lugares.map((l, i) => grande('lugar:' + i, I.pasta, 'No ' + (l.cartao ? 'cartão de memória' : 'próprio celular'), tamanho(l.livre) + ' livres', i ? '' : 'az')).join('') + (cartao ? '' : bt('procuraCartao', 'Procurar de novo')));
  }
  if (!S.avisos && !T().semAvisos) return passo(3, 4, 'Deixe o app avisar', '<p>Assim ele avisa se o cartão sair do lugar ou se houver algum problema.</p>', grande('permite:avisos', I.ok, 'Permitir', '', 'az') + bt('semAvisos', 'Agora não'));
  if (!S.bateria && !T().semBateria) return passo(4, 4, 'Deixe a nuvem sempre ligada', '<p>O celular vai perguntar se o app pode funcionar o tempo todo. Toque em <b>Permitir</b>.</p>', grande('permite:bateria', I.ok, 'Continuar', '', 'az') + bt('semBateria', 'Agora não'));
  return '';
};

// ---------- telas ----------
const novaVersao = () => {
  const a = S.atualizacao;
  if (a.situacao === 'nova') return grande('atualiza', I.leva, 'Tem versão nova', 'Toque para atualizar. Nada se perde', 'am');
  if (a.situacao === 'baixando') return `<div class="cartao"><b>Atualizando o app</b><div class="barra"><i style="width:${a.porcento}%"></i></div></div>`;
  if (a.situacao === 'instalando') return '<div class="cartao"><b>Atualizando o app</b><br><span class="m">Ele vai fechar. É só abrir de novo.</span></div>';
  return '';
};
const andamento = () => {
  if (S.enviando) {
    const p = S.enviando.total ? 100 * S.enviando.feito / S.enviando.total : 0;
    return `<div class="cartao"><b>Guardando. ${S.fila === 1 ? 'Falta 1' : 'Faltam ' + S.fila}</b><div class="barra"><i style="width:${p}%"></i></div><small>Pode usar o celular normalmente.</small></div>`;
  }
  if (!S.fila) return '';
  return `<div class="recado">${n(S.fila)} esperando para guardar.<br>${E(S.erro || 'Vão sozinhos quando você estiver em casa.')}<div style="margin-top:10px">${bt('tentaEnviar', 'Tentar agora')}</div></div>`;
};

const V = {
  inicio() {
    const p = preparo();
    if (p) return p;
    return S.modo === 'usa' ? V.usa() : V.guarda();
  },
  usa() {
    const olhando = S.olhando.total ? `Separando: ${S.olhando.feito} de ${S.olhando.total}` : '';
    return `<header class="topo"><img src="icone.jpg" alt=""><b>Oi, tia Ruth!<small class="m">${S.novos ? n(S.novos, 'arquivo novo', 'arquivos novos') : 'Tudo em dia'}${S.verificou ? '<br>Última vez: ' + quando(S.verificou) : ''}</small></b></header>` + corpo(`<div class="pilha">
${novaVersao()}${andamento()}
${grande('ver', I.ver, 'Ver o que chegou', olhando || (S.novos ? 'Apagar, guardar ou deixar' : 'Nada novo agora'), 'am', S.novos ? '' : 'disabled')}
${grande('guardaTudo', I.nuvem, 'Guardar tudo', S.novos ? n(S.novos) + ' de uma vez' : 'Nada novo para guardar', 'az', S.novos ? '' : 'disabled')}
${grande('nuvem', I.pasta, 'Meus arquivos', 'Tudo o que já está guardado')}
${S.aindaAqui ? grande('libera', I.lixo, 'Liberar espaço', `${tamanho(S.aindaAquiTam)} que já estão guardados`) : ''}
<div class="dois">${bt('verTudo', I.ver + 'Ver tudo de novo')}${bt('ajustes', I.aju + 'Mais opções')}</div></div>`);
  },
  guarda() {
    const la = S.la, usado = la.total ? 100 * (1 - la.livre / la.total) : 0;
    const problema = S.erro || (!S.wifi ? 'Este celular não está no Wi-Fi. Conecte no Wi-Fi de casa.' : '');
    return `<header class="topo"><img src="icone.jpg" alt=""><b>${problema ? 'Preciso de ajuda' : S.ligado ? 'Nuvem ligada' : 'Ligando…'}<small class="m">${problema ? E(problema) : 'Deixe este celular na tomada'}</small></b></header>` + corpo(`<div class="pilha">
${novaVersao()}${S.pendrive.situacao === 'copiando' ? copiando() : ''}
${S.amigos ? '' : grande('convite', I.qr, 'Conectar um celular', 'Mostra o quadradinho para a câmera', 'am')}
${la.total ? `<div class="cartao"><b>${n(la.n || 0, 'arquivo guardado', 'arquivos guardados')}</b><div class="barra"><i style="width:${usado}%"></i></div><small>${tamanho(la.livre)} livres de ${tamanho(la.total)}</small></div>` : ''}
${grande('nuvem', I.pasta, 'Ver os arquivos', 'Fotos, vídeos e documentos')}
${grande('pendrive', I.pen, 'Copiar para o pendrive', S.ultimoPendrive ? 'Última cópia: ' + quando(S.ultimoPendrive) : 'Encaixe o pendrive neste celular')}
${grande('pc', I.pc, 'Ver no computador', 'Para copiar pelo Chrome')}
${bt('ajustes', 'Mais opções')}</div>`);
  },

  // --- o que chegou ---
  grupos() {
    const vazio = `<div class="centro"><img class="logo" src="logo.jpg" alt=""><h1>Tudo visto!</h1><p>${S.olhando.total ? 'Ainda estou separando algumas fotos.' : 'Não falta nada.'}</p></div>${grande('inicio', I.ok, 'Voltar ao início', '', 'az meio')}`;
    return topo(tudo ? 'Ver tudo de novo' : 'O que chegou') + corpo((S.olhando.total ? `<p class="m">Ainda separando: ${S.olhando.feito} de ${S.olhando.total}. Pode ir olhando.</p>` : grupos.length ? '<p class="m">Toque em um grupo. O app pode errar na separação, então dê uma olhada.</p>' : '') +
      (grupos.map((g, i) => bt('grupo:' + g.nome, foto(g.itens[0]) + `<span>${GRUPOS[g.nome][0]}<small>${n(g.itens.length)}, ${tamanho(g.tam)}<br>${GRUPOS[g.nome][1]}</small></span>`, 'linha')).join('') || vazio));
  },
  grupo() {
    const g = grupos.find(x => x.nome === T().g);
    if (!g) return V.grupos();
    const q = g.itens.filter(o => marcados.has(o.id)), lista = !['Fotos', 'Vídeos'].includes(g.itens[0].tipo) || g.nome === 'Documentos e recibos' || g.nome === 'Repetidas';
    const tem = T().ate || 60, mostra = g.itens.slice(0, tem);
    return topo(GRUPOS[g.nome][0]) + corpo(`<div class="dois" style="margin-bottom:12px">${bt('um', I.ver + 'Ver um por um')}${bt('marcar', q.length === g.itens.length ? 'Desmarcar todos' : 'Marcar todos')}</div>` +
      (lista ? mostra.map(o => bt('marca:' + o.id, foto(o) + `<span>${E(o.nome)}<small>${E(o.motivo || o.origem)} · ${tamanho(o.tam)}</small>${previa(o)}</span><span class="marca"></span>`, 'linha', `role="checkbox" aria-checked="${marcados.has(o.id)}"`)).join('')
        : `<div class="grade">${mostra.map(o => bt('marca:' + o.id, foto(o) + '<span class="marca"></span>', '', `role="checkbox" aria-label="${E(o.nome)}" aria-checked="${marcados.has(o.id)}"`)).join('')}</div>`) +
      (g.itens.length > tem ? `<div style="margin-top:12px">${bt('mais', `Mostrar mais ${Math.min(60, g.itens.length - tem)}`, '', 'style="width:100%"')}</div>` : '')) +
      `<div class="pe"><b>${q.length ? n(q.length, 'marcado') + ', ' + tamanho(q.reduce((a, o) => a + o.tam, 0)) : 'Toque nos que você quer'}</b>${tres(q.length ? '' : 'disabled')}</div>`;
  },
  um() {
    const g = grupos.find(x => x.nome === T().g), l = g ? g.itens : [];
    if (!l.length) return V.grupos();
    const i = Math.min(T().i, l.length - 1), o = l[i];
    return topo(`${(i + 1).toLocaleString('pt-BR')} de ${l.length.toLocaleString('pt-BR')}`) + grandeFoto(o) + `<div class="pe"><div><b style="overflow-wrap:anywhere">${E(o.nome)}</b><br><small>${E(o.motivo || o.origem)} · ${tamanho(o.tam)}</small>${previa(o)}</div>${tres('')}
<div class="dois">${bt('antes', 'Anterior', '', i ? '' : 'disabled')}${bt('depois', 'Pular', '', i < l.length - 1 ? '' : 'disabled')}</div></div>`;
  },

  // --- nuvem ---
  nuvem() {
    const l = nuvem.filter(o => !o.lixo), porTipo = !T().assunto;
    const itens = porTipo ? Object.keys(CORES).map(t => [t, l.filter(o => o.tipo === t)]) : [...new Set(l.map(o => o.assunto).filter(Boolean))].sort().map(a => [a, l.filter(o => o.assunto === a)]);
    return topo('Meus arquivos') + corpo((semNuvem ? `<p class="recado ruim">${E(semNuvem)}</p>` : '') + `<div class="abas">${bt('aba:', 'Por tipo', '', `aria-pressed="${porTipo}"`)}${bt('aba:1', 'Por assunto', '', `aria-pressed="${!porTipo}"`)}</div>
<div class="tipos">${itens.filter(x => x[1].length).map(([k, v]) => bt((porTipo ? 'tipo:' : 'assunto:') + k, (porTipo && !['Fotos', 'Vídeos'].includes(k) ? `<span class="foto">${selo(k)}</span>` : foto(v[v.length - 1])) + E(k) + `<small>${n(v.length)}</small>`)).join('')}</div>` +
      (l.length ? '' : '<p>Ainda não tem nada guardado.</p>') + `<div class="pilha" style="margin-top:22px">${S.modo === 'usa' && l.length ? bt('pendrive', 'Copiar para o pendrive') : ''}${bt('lixeira', 'Lixeira')}</div>`);
  },
  estilos() {
    const l = nuvem.filter(o => !o.lixo && o.tipo === T().tipo), e = [...new Set(l.map(o => o.estilo))];
    return topo(E(T().tipo)) + corpo(e.map(x => { const k = l.filter(o => o.estilo === x); return bt('estilo:' + x, foto(k[k.length - 1]) + `<span>${E(nomeEstilo(x))}<small>${n(k.length)}</small></span>`, 'linha'); }).join('') || '<p>Vazio.</p>');
  },
  pasta() {
    const t = T(), l = filtra(t), meses = [...new Set(l.map(o => o.mes))].sort().reverse(), ate = t.ate || 90;
    let resta = ate;
    const doc = l[0] && !['Fotos', 'Vídeos'].includes(l[0].tipo) || t.estilo === 'Documentos e recibos';
    return topo(E(t.assunto || (t.estilo ? nomeEstilo(t.estilo) : t.tipo))) + corpo(meses.map(m => {
      const k = l.filter(o => o.mes === m).reverse().slice(0, Math.max(0, resta));
      resta -= k.length;
      return k.length ? `<h2>${nomeMes(m)}</h2>` + (doc ? k.map(o => bt('abre:' + o.id, foto(o) + `<span>${E(o.nome)}<small>${tamanho(o.tam)}</small>${previa(o)}</span>`, 'linha')).join('') : `<div class="grade">${k.map(o => bt('abre:' + o.id, foto(o), '', `aria-label="${E(o.nome)}"`)).join('')}</div>`) : '';
    }).join('') + (l.length > ate ? `<div style="margin-top:12px">${bt('mais', 'Mostrar mais', '', 'style="width:100%"')}</div>` : '') || '<p>Vazio.</p>');
  },
  item() {
    const o = nuvem.find(x => x.id === T().id);
    if (!o) return V.nuvem();
    return topo(E(o.nome)) + grandeFoto(o) + `<div class="pe"><div><small>${nomeMes(o.mes)} · ${tamanho(o.tam)}${o.assunto ? ' · ' + E(o.assunto) : ''}</small>${previa(o)}</div>
<div class="tres">${bt('mostra', I.ver + (o.tipo === 'Vídeos' ? 'Assistir' : 'Abrir'), 'az')}${bt('manda', I.manda + 'Mandar')}${bt('lixo', I.lixo + 'Apagar', 've')}</div>
<div class="dois">${S.modo === 'usa' ? bt('traz', 'Trazer para este celular') : ''}${o.tipo === 'Fotos' ? bt('muda', 'Mudar de lugar') : ''}</div></div>`;
  },
  lixeira() {
    const l = nuvem.filter(o => o.lixo);
    return topo('Lixeira') + corpo(`<p>O que você apaga da nuvem fica aqui por 30 dias.</p>` + (l.map(o => `<div class="linha cartao">${foto(o)}<span>${E(o.nome)}<br>${bt('restaura:' + o.id, 'Trazer de volta', '', 'style="margin-top:8px"')}</span></div>`).join('') || '<p><b>A lixeira está vazia.</b></p>'));
  },

  // --- celular que guarda ---
  qr() {
    return topo('Conectar um celular') + corpo(qr ? `<ol style="text-align:left"><li>No <b>celular que você usa</b>, abra este mesmo app.</li><li>Toque em <b>Apontar a câmera</b> e aponte para cá.</li></ol><div class="qr">${qr}</div><p class="m" style="margin-top:12px">Vale por 10 minutos e para um celular só.</p>` : '<p>Só um instante…</p>', 'centro');
  },
  pc() {
    return topo('Ver no computador') + corpo(!pc ? '<p>Só um instante…</p>' : `<ol><li>No computador, no mesmo Wi-Fi, abra o Chrome.</li><li>Digite este endereço, com o <b>https</b> na frente:<br><span class="ende">${E(pc.endereco)}</span></li>
<li>O Chrome vai dizer que a conexão <b>não é particular</b>, porque o endereço é deste celular e não de um site. Toque em <b>Avançado</b> e depois em <b>Ir para</b>.</li><li>Digite o código:<div class="codigo">${pc.codigo.slice(0, 4)}-${pc.codigo.slice(4)}</div></li></ol>
${grande('fechaPc', I.ok, 'Terminei', 'Fecha o acesso do computador', 'az')}`);
  },

  // --- mais opções ---
  ajustes() {
    const a = S.atualizacao, sit = { procurando: 'Procurando…', atual: 'Você já tem a mais nova.', erro: 'Não consegui verificar agora. Veja a internet.', nova: 'Tem a versão ' + E(a.versao), baixando: `Baixando: ${a.porcento}%`, instalando: 'Instalando…' }[a.situacao] || '';
    return topo('Mais opções') + corpo(`<h2 style="margin-top:4px">Atualização do app</h2><div class="pilha">
<p style="margin:0">Versão ${E(S.versao)}. ${sit}</p>
${bt('atualiza', a.situacao === 'nova' ? 'Atualizar agora' : 'Procurar atualização', a.situacao === 'nova' ? 'am' : '', ['procurando', 'baixando', 'instalando'].includes(a.situacao) ? 'disabled' : '')}
${chave('sozinho', a.sozinho, 'Atualizar sozinho', 'Procura toda vez que o app abre')}</div>` +
      (S.modo === 'usa' ? `<h2>Meu celular</h2><div class="pilha">${chave('tirar', S.tirar === 'sim', 'Tirar do celular depois de guardar', 'Libera espaço. As fotos deixam de abrir na conversa do WhatsApp')}
${chave('audios', S.audios, 'Mostrar também os áudios', 'Gravações recebidas no WhatsApp')}</div>
<h2>Celular que guarda</h2><p>${S.servidor ? E(S.servidor) + '. ' : ''}${S.visto ? 'Última conversa: ' + quando(S.visto) : ''}</p>${bt('leQr', 'Conectar de novo')}`
        : `<h2>Celulares conectados</h2>${amigos.map(x => `<div class="linha cartao"><span>${E(x.nome)}<small>Desde ${quando(x.desde)}</small></span>${bt('desconecta:' + x.id, 'Tirar')}</div>`).join('') || '<p>Nenhum ainda.</p>'}${bt('convite', 'Conectar um celular')}
<h2>Onde está guardando</h2><p style="overflow-wrap:anywhere">${E(S.pasta)}</p>`));
  },
};
const chave = (a, ligado, titulo, sub) => bt('chave:' + a, `<span>${titulo}<small>${sub}</small></span><i></i>`, 'chave', `role="switch" aria-checked="${!!ligado}"`);
const tres = d => `<div class="tres">${bt('decide:apagar', I.lixo + 'Apagar', 've', d)}${bt('decide:deixar', I.fica + 'Deixar', '', d)}${bt('decide:guardar', I.nuvem + 'Guardar', 'az', d)}</div>`;
const grandeFoto = o => `<div class="grande" id="grande" data-id="${o.id}">${temImagem(o) ? `<img alt="" src="mini/${onde(o)}/${o.id}?g" data-tipo="${o.tipo}">` : `<span class="foto">${selo(o.tipo)}</span>`}</div>`;
const copiando = () => `<div class="cartao"><b>Copiando para o pendrive</b><div class="barra"><i style="width:${S.pendrive.total ? 100 * S.pendrive.feito / S.pendrive.total : 0}%"></i></div><small>${S.pendrive.feito} de ${S.pendrive.total}. Não tire o pendrive ainda.</small><div style="margin-top:10px">${bt('paraPendrive', 'Parar')}</div></div>`;
const filtra = t => nuvem.filter(o => !o.lixo && (t.assunto ? o.assunto === t.assunto : o.tipo === t.tipo && (t.estilo === undefined || o.estilo === t.estilo)));

let desenhada = '';
function desenha(outra) {
  if (!S) return;
  const t = document.getElementById('tela'), rola = t.querySelector('.corpo'), y = rola ? rola.scrollTop : 0;
  const h = V[T().v]() + (folha ? `<div class="folha" role="dialog" aria-modal="true"><div>${folha.h}</div></div>` : '');
  if (h === desenhada) return;
  desenhada = h;
  const eraFolha = t.querySelector('.folha');
  t.innerHTML = h;
  const novo = t.querySelector('.corpo');
  if (novo) {
    if (outra && !folha && !eraFolha) { novo.scrollTop = T().y || 0; } else novo.scrollTop = y;
    novo.addEventListener('scroll', () => { T().y = novo.scrollTop; }, { passive: true });
  }
}

/** Pergunta em uma folha por cima da tela. Devolve o valor do botão, ou null se ela voltar. */
const pergunta = (titulo, texto, botoes) => new Promise(ok => {
  folha = { ok, h: `<h1>${titulo}</h1>${texto ? `<p>${texto}</p>` : ''}<div class="pilha">${botoes.map(([v, r, c, s]) => bt('responde:' + v, `<span>${r}${s ? `<small>${s}</small>` : ''}</span>`, 'g ' + (c || ''))).join('')}${bt('responde:', 'Voltar')}</div>` };
  desenha();
});

// ---------- buscar dados ----------
let lidos = 0; // quando os grupos foram buscados
let buscando = false, denovo = false, ultimoPendrive = '';
async function mudou() {
  if (buscando) { denovo = true; return; }
  buscando = true;
  try {
    S = await chama('estado');
    const v = T().v;
    // dentro de um grupo a lista fica parada, para a foto não trocar enquanto ela olha
    if (v === 'grupos' && !folha && (Date.now() - lidos > 4000 || !S.olhando.total)) await buscaGrupos();
    if (S.modo === 'guarda' && ['nuvem', 'estilos', 'pasta', 'lixeira'].includes(v)) nuvem = await chama('lista').catch(() => nuvem);
    if (v === 'qr' && qr && S.convite === false) { inicio(); avisa(S.amigos ? 'Pronto! Os dois celulares estão juntos.' : 'O quadradinho venceu. Toque de novo para gerar outro.'); qr = null; }
    if (v === 'pc' && pc && !S.pc) { pc = null; inicio(); }
    if (ultimoPendrive === 'copiando' && S.pendrive.situacao !== 'copiando') {
      const p = S.pendrive, copiados = p.feito - p.falhas - p.pulados;
      avisa(p.situacao === 'pronto' ? `Pronto! Pode tirar o pendrive. ${copiados ? n(copiados, 'copiado') : 'Já estava tudo lá'}.` : p.situacao === 'parado' ? 'Parei a cópia. O que já foi está no pendrive.' : 'Alguns arquivos não foram. Veja se o pendrive está bem encaixado e se tem espaço.');
    }
    ultimoPendrive = S.pendrive.situacao;
    desenha();
  } finally {
    buscando = false;
    if (denovo) { denovo = false; mudou(); }
  }
}
async function buscaGrupos() { grupos = await chama('grupos', { tudo }); lidos = Date.now(); }
async function buscaNuvem() {
  try {
    nuvem = await chama('lista', { rapido: true });
    desenha();
    if (S.modo === 'usa') nuvem = await chama('lista');
    semNuvem = '';
  } catch (e) { semNuvem = e; }
  desenha();
}

/** Na primeira vez, pergunta se o que foi guardado sai do celular. Depois lembra (muda em Mais opções). */
async function tirarDepois() {
  if (S.tirar) return S.tirar === 'sim';
  const r = await pergunta('Depois de guardar, o que faço com a cópia deste celular?', 'Só vou perguntar uma vez. Dá para mudar em Mais opções.', [['sim', 'Tirar do celular', 'az', 'Libera espaço. A foto não abre mais na conversa do WhatsApp'], ['nao', 'Deixar aqui também', '', 'Fica nos dois celulares']]);
  if (!r) return null;
  S = await chama('ajuste', { tirar: r === 'sim' });
  return r === 'sim';
}
function atualizaUm(sumiu) {
  const g = grupos.find(x => x.nome === T().g);
  if (g) g.itens = g.itens.filter(o => !sumiu.includes(o.id));
  grupos = grupos.filter(x => x.itens.length);
  if (!grupos.some(x => x.nome === T().g)) while (T().v !== 'grupos' && pilha.length > 1) pilha.pop();
}

// ---------- o que cada botão faz ----------
const A = {
  voltar: volta,
  inicio() { inicio(); desenha(true); },
  responde(v) { const f = folha; folha = null; desenha(); f.ok(v || null); },
  async modo(m) {
    if (m === 'guarda' && !await pergunta('Este celular vai ficar em casa?', 'Ele guarda tudo e precisa ficar na tomada e no Wi-Fi.', [['sim', 'Sim, é este', 'az']])) return;
    S = await chama('modo', { modo: m });
    desenha(true);
  },
  async permite(q) { await chama('permite', { oque: q }); },
  semAvisos() { T().semAvisos = true; desenha(); },
  semBateria() { T().semBateria = true; desenha(); },
  procuraCartao() { lugares = null; desenha(); },
  async lugar(i) {
    const l = lugares[i];
    if (!l.cartao && lugares.some(x => x.cartao) && !await pergunta('Guardar no próprio celular?', 'O cartão de memória costuma ter mais espaço e pode ser lido no computador.', [['sim', 'Guardar no celular']])) return;
    S = await chama('guardaEm', { pasta: l.pasta });
    desenha(true);
  },
  async leQr() { await chama('leQr'); },
  async ver() { tudo = false; await buscaGrupos(); vai('grupos'); },
  async verTudo() { tudo = true; await buscaGrupos(); vai('grupos'); },
  async guardaTudo() {
    const r = await pergunta(`Guardar ${n(S.novos, 'arquivo novo', 'arquivos novos')}?`, 'Vai tudo para o outro celular, separado em pastas. Se quiser jogar algo fora antes, use Ver o que chegou.', [['sim', 'Guardar tudo', 'az']]);
    if (!r) return;
    const tirar = await tirarDepois();
    if (tirar === null) return;
    await chama('guardaTudo', { tirar });
    avisa('Combinado! Estou guardando.');
    await mudou();
  },
  async tentaEnviar() { await chama('tentaEnviar'); avisa('Procurando o outro celular…'); },
  async libera() {
    if (!await pergunta('Liberar espaço?', `Vou tirar deste celular ${n(S.aindaAqui, 'arquivo que já está guardado', 'arquivos que já estão guardados')}. Antes, confiro cada um. As fotos do WhatsApp deixam de abrir na conversa.`, [['sim', 'Tirar deste celular', 'az', 'Continuam em Meus arquivos']])) return;
    avisa('Conferindo…');
    const r = await chama('libera');
    avisa(r.n ? `Pronto! Liberei ${tamanho(r.tam)}.` : 'Não achei nada seguro para tirar agora.');
    await mudou();
  },
  grupo(g) { marcados = new Set(grupos.find(x => x.nome === g).itens.map(o => o.id)); vai('grupo', { g }); },
  marca(id) { marcados.has(id) ? marcados.delete(id) : marcados.add(id); desenha(); },
  marcar() { const l = grupos.find(x => x.nome === T().g).itens, todos = l.every(o => marcados.has(o.id)); marcados = new Set(todos ? [] : l.map(o => o.id)); desenha(); },
  mais() { T().ate = (T().ate || (T().v === 'grupo' ? 60 : 90)) + 60; desenha(); },
  um() { vai('um', { g: T().g, i: 0 }); },
  antes() { T().i = Math.max(0, T().i - 1); desenha(); },
  depois() { const l = grupos.find(x => x.nome === T().g).itens; T().i = Math.min(l.length - 1, T().i + 1); desenha(); },
  async decide(oque) {
    const g = grupos.find(x => x.nome === T().g), um = T().v === 'um';
    const ids = um ? [g.itens[Math.min(T().i, g.itens.length - 1)].id] : g.itens.filter(o => marcados.has(o.id)).map(o => o.id);
    const q = ids.length;
    let tirar = false;
    if (oque === 'apagar' && !await pergunta(`Apagar ${q === 1 ? 'este arquivo' : n(q)}?`, `${q === 1 ? 'Ele some' : 'Eles somem'} deste celular e <b>não ${q === 1 ? 'vai' : 'vão'} para a nuvem</b>. Não dá para desfazer.`, [['sim', 'Apagar para sempre', 've']])) return;
    if (oque === 'guardar') { tirar = await tirarDepois(); if (tirar === null) return; }
    const texto = { apagar: q === 1 ? 'Apagado.' : n(q, 'apagado') + '.', guardar: q === 1 ? 'Vai para a nuvem.' : n(q) + ' vão para a nuvem.', deixar: 'Certo, fica no celular.' }[oque];
    await chama('decide', { ids, oque, tirar });
    atualizaUm(ids);
    avisa(texto);
    desenha(!um);
    mudou();
  },
  async nuvem() { vai('nuvem'); await buscaNuvem(); },
  aba(a) { T().assunto = !!a; desenha(); },
  tipo(tipo) { const e = new Set(nuvem.filter(o => !o.lixo && o.tipo === tipo).map(o => o.estilo)); e.size > 1 || !e.has('') ? vai('estilos', { tipo }) : vai('pasta', { tipo }); },
  estilo(estilo) { vai('pasta', { tipo: T().tipo, estilo }); },
  assunto(assunto) { vai('pasta', { assunto }); },
  abre(id) { vai('item', { id }); },
  async mostra() { avisa('Abrindo…'); await chama('abre', { id: T().id, onde: 'abrir' }); },
  async manda() { avisa('Só um instante…'); await chama('abre', { id: T().id, onde: 'abrir', mandar: true }); },
  async traz() { avisa('Trazendo…'); await chama('traz', { id: T().id, onde: 'baixar' }); avisa('Pronto! Está na pasta Download, em “Nuvem da Tia Ruth”.'); },
  async lixo() {
    if (!await pergunta('Apagar da nuvem?', 'Vai para a lixeira e fica lá por 30 dias.', [['sim', 'Mandar para a lixeira', 've']])) return;
    troca(await chama('lixo', { ids: [T().id] }));
    volta();
    avisa('Está na lixeira.');
  },
  async restaura(id) { troca(await chama('restaura', { ids: [id] })); avisa('Voltou para o lugar.'); desenha(); },
  async muda() {
    const o = nuvem.find(x => x.id === T().id);
    const r = await pergunta('Que tipo de foto é esta?', '', ESTILOS.map(e => [e, nomeEstilo(e), e === o.estilo ? 'am' : '']));
    if (!r) return;
    const s = ['Pessoas', 'Fotos de câmera', 'Outras fotos'].includes(r) ? await pergunta('E o assunto?', '', [...ASSUNTOS, 'Nenhum'].map(a => [a, a, a === o.assunto ? 'am' : ''])) : 'Nenhum';
    if (!s) return;
    troca(await chama('organiza', { ids: [o.id], estilo: r, assunto: s === 'Nenhum' ? '' : s }));
    avisa('Mudei de lugar.');
    desenha();
  },
  lixeira() { vai('lixeira'); },
  async pendrive() {
    if (!await pergunta('Copiar tudo para o pendrive', 'Encaixe o pendrive no celular. Na próxima tela, abra o menu ☰, escolha o <b>pendrive</b> e toque em <b>Usar esta pasta</b>. Se esse botão estiver apagado, toque antes em <b>Criar nova pasta</b>. O que já estiver lá não é copiado de novo, e nada do pendrive é apagado.', [['sim', 'Já encaixei', 'az']])) return;
    inicio();
    await chama('pendrive');
  },
  async paraPendrive() { await chama('paraPendrive'); },
  async convite() {
    qr = null;
    vai('qr');
    try {
      const c = await chama('convite');
      let d = '';
      for (let i = 0; i < c.pontos.length; i++) if (c.pontos[i] === '1') d += `M${i % c.lado} ${Math.floor(i / c.lado)}h1v1h-1z`;
      qr = `<svg viewBox="0 0 ${c.lado} ${c.lado}" shape-rendering="crispEdges" role="img" aria-label="Código para conectar"><path d="${d}"/></svg>`;
      S.convite = true;
      desenha();
    } catch (e) { volta(); throw e; }
  },
  async pc() { pc = null; vai('pc'); try { pc = await chama('pc'); S.pc = true; desenha(); } catch (e) { volta(); throw e; } },
  async fechaPc() { pc = null; await chama('fechaPc'); inicio(); await mudou(); },
  async ajustes() { if (S.modo === 'guarda') amigos = await chama('amigos').catch(() => []); vai('ajustes'); },
  async desconecta(id) {
    if (!await pergunta('Tirar este celular?', 'Ele deixa de ver a nuvem. Os arquivos guardados continuam aqui.', [['sim', 'Tirar', 've']])) return;
    await chama('desconecta', { id });
    amigos = await chama('amigos');
    desenha();
  },
  async chave(q) {
    const liga = q === 'sozinho' ? !S.atualizacao.sozinho : q === 'tirar' ? S.tirar !== 'sim' : !S.audios;
    S = await chama('ajuste', { [q]: liga });
    desenha();
  },
  async atualiza() {
    if (S.atualizacao.situacao === 'nova' && !S.atualizacao.podeInstalar) {
      if (await pergunta('Só na primeira vez', 'O celular vai pedir para liberar este app. <b>Ligue a chavinha</b> e volte para cá. A atualização começa sozinha.', [['sim', 'Continuar', 'az']])) await chama('permite', { oque: 'instalar' });
      return;
    }
    await (S.atualizacao.situacao === 'nova' ? chama('atualiza') : chama('procuraVersao'));
  },
};
const troca = l => l.forEach(o => { const i = nuvem.findIndex(x => x.id === o.id); if (i >= 0) nuvem[i] = o; });

// chamadas pelo app
async function leu(texto) {
  if (!texto) return;
  avisa('Juntando os dois celulares…');
  try {
    await chama('pareia', { texto });
    inicio();
    await mudou();
    avisa('Pronto! Os dois celulares estão juntos.');
  } catch (e) { avisa(e); }
}
function recebeu(q) { avisa(q === 1 ? 'Recebi! Vai para a nuvem.' : `Recebi ${q} arquivos! Vão para a nuvem.`); mudou(); }

let ocupado = false;
document.addEventListener('click', async e => {
  document.getElementById('aviso').className = '';
  const b = e.target.closest('[data-a]');
  if (!b || b.disabled) return;
  const [a, ...r] = b.dataset.a.split(':');
  // enquanto uma ação roda, só valem as respostas da pergunta aberta e o Voltar
  if (ocupado && a !== 'responde' && a !== 'voltar') return;
  if (a === 'responde' || a === 'voltar') { A[a](r.join(':')); return; }
  ocupado = true;
  try { await A[a](r.join(':')); } catch (x) { avisa(typeof x === 'string' ? x : 'Não deu certo. Tente de novo.'); console.error(a, x); }
  ocupado = false;
});
// passar com o dedo, para os lados, na tela "um por um" e nas fotos da nuvem
let x0 = null;
document.addEventListener('pointerdown', e => { x0 = e.target.closest('#grande') ? e.clientX : null; });
document.addEventListener('pointerup', e => {
  if (x0 === null) return;
  const d = e.clientX - x0;
  x0 = null;
  if (Math.abs(d) < 45 || folha) return;
  if (T().v === 'um') { d < 0 ? A.depois() : A.antes(); return; }
  if (T().v !== 'item') return;
  const de = pilha[pilha.length - 2], l = de.v === 'pasta' ? filtra(de).sort((a, b) => b.mes.localeCompare(a.mes) || nuvem.indexOf(b) - nuvem.indexOf(a)) : [], i = l.findIndex(o => o.id === T().id) + (d < 0 ? 1 : -1);
  if (l[i]) { T().id = l[i].id; desenha(); }
});
document.addEventListener('visibilitychange', () => { if (!document.hidden) mudou(); });
mudou();
