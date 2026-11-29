(() => {
  'use strict';

  // As variantes preenchidas reutilizam a silhueta da versão de contorno.
  const preenchimentoSuave = 'fill="currentColor" fill-opacity="0.18"';
  const desenho = (contorno, detalhes = '', preenchido = false) =>
    `<path d="${contorno}"${preenchido ? ` ${preenchimentoSuave}` : ''}/>${detalhes}`;

  const coracao = 'M12 21c-2-1.5-9-6.2-9-12a4.8 4.8 0 0 1 9-2.3A4.8 4.8 0 0 1 21 9c0 5.8-7 10.5-9 12Z';
  const circulo = 'M21 12a9 9 0 1 1-18 0 9 9 0 0 1 18 0Z';
  const triangulo = 'M10.5 4.7a1.7 1.7 0 0 1 3 0l7.4 13a1.7 1.7 0 0 1-1.5 2.5H4.6a1.7 1.7 0 0 1-1.5-2.5Z';
  const alerta = '<path d="M12 8v4.5m0 3.5h.01"/>';
  const visto = '<path d="m8 12 2.7 2.7L16 9.5"/>';
  const pessoa = 'M13 7a3.5 3.5 0 1 1-7 0 3.5 3.5 0 0 1 7 0ZM3 20v-2a5 5 0 0 1 5-5h3a5 5 0 0 1 5 5v2Z';
  const adicionar = '<path d="M19 6v6m-3-3h6"/>';
  const grupo = 'M13 7.5a3.5 3.5 0 1 1-7 0 3.5 3.5 0 0 1 7 0ZM3 20v-1.5A5.5 5.5 0 0 1 8.5 13h2a5.5 5.5 0 0 1 5.5 5.5V20ZM16 5a3 3 0 0 1 0 6m2 2.7a4.5 4.5 0 0 1 3 4.3v2h-2.5';
  const calendario = '<rect x="3" y="5" width="18" height="16" rx="3"/><path d="M7.5 3v4m9-4v4M3 10h18"/>';
  const ampulheta = 'M6 3h12v3c0 2.6-1.6 4-4.4 6 2.8 2 4.4 3.4 4.4 6v3H6v-3c0-2.6 1.6-4 4.4-6C7.6 10 6 8.6 6 6Z';

  const ICONES = {
    'heart-pulse-fill': desenho(coracao, '<path d="M6 12h3l1.5-3 2.5 6 1.5-3H18"/>', true),
    calendar3: `${calendario}<path d="M8 14h.01m4 0h.01m4 0h.01M8 17.5h.01m4 0h.01m4 0h.01"/>`,
    circle: desenho(circulo),
    'check-circle-fill': desenho(circulo, visto, true),
    'bar-chart-line': '<path d="M3.5 4v16.5H21M8 16v-4m5 4V8m5 8V5"/>',
    'list-check': '<path d="m3 7 1.5 1.5L7 6m-4 7 1.5 1.5L7 12m-4 7 1.5 1.5L7 18m4-10h10m-10 6h10m-10 6h10"/>',
    'person-plus': desenho(pessoa, adicionar),
    heart: desenho(coracao),
    tv: '<rect x="3" y="4.5" width="18" height="13" rx="2.5"/><path d="M8 21h8m-4-3.5V21"/>',
    'exclamation-circle-fill': desenho(circulo, alerta, true),
    'chat-left-text': '<path d="M6 4h12a3 3 0 0 1 3 3v8a3 3 0 0 1-3 3H8l-5 3v-14a3 3 0 0 1 3-3Z"/><path d="M7.5 9h9m-9 4h6"/>',
    'check-circle': desenho(circulo, visto),
    'info-circle': desenho(circulo, '<path d="M12 11v5m0-8h.01"/>'),
    'clipboard2-pulse': '<path d="M9 5H7a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V7a2 2 0 0 0-2-2h-2"/><rect x="9" y="3" width="6" height="4" rx="1.5"/><path d="M8 14h2l1.2-2.7 1.8 5 1.2-2.3H16"/>',
    'arrows-fullscreen': '<path d="M9 4H4v5m0-5 6 6m5-6h5v5m0-5-6 6M4 15v5h5m-5 0 6-6m10 1v5h-5m5 0-6-6"/>',
    'person-plus-fill': desenho(pessoa, adicionar, true),
    'megaphone-fill': desenho('M10 9 19 5v14l-9-4H6a3 3 0 0 1 0-6Z', '<path d="M10 9v6m-4 0 1.4 4.2a1.6 1.6 0 0 0 3-.9L9.4 15m12.1-4v2"/>', true),
    people: desenho(grupo),
    'exclamation-triangle-fill': desenho(triangulo, alerta, true),
    'check2-circle': '<path d="M20.8 11a9 9 0 1 1-4.1-6.6M8 11.5l3.2 3.2L20.5 6"/>',
    'wifi-off': '<path d="m3.5 3.5 17 17M3 8.5a15 15 0 0 1 2.7-1.7m4-1.2A15 15 0 0 1 21 8.5M5.7 12a10.2 10.2 0 0 1 4.2-2m5 .2a10.2 10.2 0 0 1 3.4 1.8M8.7 15.5a5.2 5.2 0 0 1 6.6 0M12 19h.01"/>',
    'fullscreen-exit': '<path d="M4 9h5V4m0 5L4 4m16 5h-5V4m0 5 5-5M4 15h5v5m0-5-5 5m16-5h-5v5m0-5 5 5"/>',
    'play-fill': desenho('M8 5.7a1 1 0 0 1 1.5-.9l9.4 6.3a1.1 1.1 0 0 1 0 1.8l-9.4 6.3a1 1 0 0 1-1.5-.9Z', '', true),
    'arrow-left': '<path d="M20 12H4m7-7-7 7 7 7"/>',
    'shield-check': '<path d="M12 3c2.4 1.7 5 2.5 8 3v5.3c0 4.6-3.4 7.8-8 9.7-4.6-1.9-8-5.1-8-9.7V6c3-.5 5.6-1.3 8-3Z"/><path d="m8.8 12 2.2 2.2 4.3-4.5"/>',
    'arrow-repeat': '<path d="M4 10a8 8 0 0 1 13.7-4.3L21 9m0-5v5h-5M20 14a8 8 0 0 1-13.7 4.3L3 15m0 5v-5h5"/>',
    'check-lg': '<path d="m4 12 5 5L20 6"/>',
    hospital: '<rect x="4" y="3.5" width="16" height="17" rx="2.5"/><path d="M12 6.5v6m-3-3h6m-6 11v-5h6v5"/>',
    'pie-chart': '<path d="M10 4a8.5 8.5 0 1 0 10 10H10Z"/><path d="M14 3v7h7a8 8 0 0 0-7-7Z"/>',
    'exclamation-triangle': desenho(triangulo, alerta),
    'person-check-fill': desenho(pessoa, '<path d="m16.5 9 1.8 1.8 3.3-3.6"/>', true),
    'people-fill': desenho(grupo, '', true),
    'hourglass-split': `${desenho(ampulheta)}<path d="M4 3h16M4 21h16M6.6 8h10.8M7 18l5-3 5 3"/>`,
    'calendar-check': `${calendario}<path d="m8.5 15.3 2.3 2.3 4.7-4.6"/>`,
    'check2-all': '<path d="m3 12 4 4L17 6m-5 10 2 2 7-7"/>',
    printer: '<path d="M7 8V3.5h10V8M7 17H5a2 2 0 0 1-2-2v-4a3 3 0 0 1 3-3h12a3 3 0 0 1 3 3v4a2 2 0 0 1-2 2h-2"/><path d="M7 14.5h10v6H7Zm9.5-3h.01"/>',
    'hourglass-bottom': `${desenho(ampulheta)}<path d="M4 3h16M4 21h16"/><path d="M6 21v-2l6-4 6 4v2Z" ${preenchimentoSuave}/>`,
    'person-lines-fill': desenho('M11 7.5a3.5 3.5 0 1 1-7 0 3.5 3.5 0 0 1 7 0ZM2.5 20v-2a4.5 4.5 0 0 1 4.5-4.5h1a4.5 4.5 0 0 1 4.5 4.5v2Z', '<path d="M15 7h6m-6 5h6m-5 5h5"/>', true),
    stopwatch: '<circle cx="12" cy="13.5" r="7.5"/><path d="M9.5 3h5M12 3v3m5.2 2.1 1.8-1.8M12 10v3.5l2 1.5"/>',
    trash3: '<path d="M3.5 6.5h17M9 6.5V4.8A1.8 1.8 0 0 1 10.8 3h2.4A1.8 1.8 0 0 1 15 4.8v1.7m3.5 0-.8 12a2.5 2.5 0 0 1-2.5 2.5H8.8a2.5 2.5 0 0 1-2.5-2.5l-.8-12m4.5 4v6m4-6v6"/>',
    lightbulb: '<path d="M8.5 17v-1.2c0-1.1-.6-1.8-1.3-2.6a6.2 6.2 0 1 1 9.6 0c-.7.8-1.3 1.5-1.3 2.6V17Zm1 3.5h5"/>',
    'x-lg': '<path d="m5 5 14 14M19 5 5 19"/>',
    'person-dash': desenho(pessoa, '<path d="M16 9h6"/>'),
  };

  function trocarIcone(elemento) {
    for (const classe of elemento.classList) {
      if (!classe.startsWith('bi-')) continue;

      const nome = classe.slice(3);
      if (!Object.prototype.hasOwnProperty.call(ICONES, nome)) continue;

      elemento.classList.remove('bi', classe);
      elemento.classList.add('ic');
      elemento.dataset.icone = nome;

      // Marca do sistema (logo do topo): coração cheio com brilho e o batimento vazado
      if (nome === 'heart-pulse-fill' && elemento.closest('.logo-icon')) {
        elemento.classList.add('ic-marca');
        elemento.innerHTML = `<svg viewBox="0 0 24 24" width="1em" height="1em"
          aria-hidden="true" focusable="false">
          <defs>
            <linearGradient id="marcaBrilho" x1="0" y1="0" x2="0" y2="1">
              <stop offset="0" stop-color="#ffffff"/>
              <stop offset="1" stop-color="#d9f4f1"/>
            </linearGradient>
          </defs>
          <path d="M12 20.6c-.3 0-.6-.1-.8-.3C8.4 18 3 13.9 3 8.9 3 6.1 5.1 4 7.7 4c1.8 0 3.3.9 4.3 2.4C13 4.9 14.5 4 16.3 4 18.9 4 21 6.1 21 8.9c0 5-5.4 9.1-8.2 11.4-.2.2-.5.3-.8.3Z"
            fill="url(#marcaBrilho)"/>
          <path d="M3.6 11.6h4.3l1.6-2.9 2.6 5.6 1.8-3.6 1.1 1h5.4"
            fill="none" stroke="var(--acao, #0b7a75)" stroke-width="1.9"
            stroke-linecap="round" stroke-linejoin="round"/>
        </svg>`;
        return;
      }

      elemento.innerHTML = `<svg viewBox="0 0 24 24" width="1em" height="1em"
        aria-hidden="true" focusable="false" fill="none" stroke="currentColor"
        stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">${ICONES[nome]}</svg>`;
      return;
    }
  }

  function iniciar() {
    const corpo = document.body;
    if (!corpo || document.getElementById('icones-svg-estilo')) return;

    const estilo = document.createElement('style');
    estilo.id = 'icones-svg-estilo';
    estilo.textContent = `
      i.ic { display:inline-flex; align-items:center; justify-content:center; line-height:1; vertical-align:-0.125em; }
      i.ic svg { width:1em; height:1em; display:block; overflow:visible; }
    `;
    document.head.appendChild(estilo);

    corpo.querySelectorAll('i.bi').forEach(trocarIcone);

    // Examina somente os elementos inseridos e seus descendentes.
    const observador = new MutationObserver((mutacoes) => {
      for (const mutacao of mutacoes) {
        for (const no of mutacao.addedNodes) {
          if (no.nodeType !== Node.ELEMENT_NODE || !corpo.contains(no)) continue;

          if (no.matches('i.bi')) trocarIcone(no);
          no.querySelectorAll('i.bi').forEach(trocarIcone);
        }
      }
    });

    observador.observe(corpo, { childList: true, subtree: true });
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', iniciar, { once: true });
  } else {
    iniciar();
  }
})();
