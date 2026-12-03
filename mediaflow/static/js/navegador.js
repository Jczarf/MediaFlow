// Sintaxe antiga de propósito: este arquivo precisa rodar onde o restante não roda.
(function () {
    var suporta = "popover" in HTMLElement.prototype && "showModal" in (window.HTMLDialogElement || Object).prototype &&
        window.CSS && CSS.supports && CSS.supports("selector(:has(a))") && "any" in (window.AbortSignal || {});
    if (!suporta) document.getElementById("navegador-antigo").hidden = false;
})();
