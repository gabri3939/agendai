// Aplica o tema ANTES da renderização (evita "piscar" claro→escuro).
// Arquivo externo (não inline) para manter a Content-Security-Policy restrita.
;(function () {
  var pref = 'system'
  try {
    pref = localStorage.getItem('agendai-theme') || 'system'
  } catch (e) {}
  var dark = pref === 'dark' || (pref === 'system' && window.matchMedia('(prefers-color-scheme: dark)').matches)
  document.documentElement.classList.toggle('dark', dark)
})()
