// Ordem aleatória da fila de músicas.

/** Cada nova entra num lugar qualquer depois da atual: a que toca e as que já tocaram ficam onde estão. */
export function sortearNovas(faixas, indice, novas, acaso = Math.random) {
    for (const nova of novas) faixas.splice(indice + 1 + Math.floor(acaso() * (faixas.length - indice)), 0, nova);
}

/** Uma lista nova com a atual em primeiro e as outras sorteadas depois dela. */
export function sortearDepois(faixas, indice, acaso = Math.random) {
    const sorteadas = [faixas[indice]];
    sortearNovas(sorteadas, 0, faixas.filter((_, i) => i !== indice), acaso);
    return sorteadas;
}
