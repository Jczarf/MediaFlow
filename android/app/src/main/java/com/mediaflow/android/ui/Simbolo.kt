package com.mediaflow.android.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

internal object Simbolo {
    /** Marca do MediaFlow: "m" de traço contínuo com a perna final em seta de download. */
    val Marca = ImageVector.Builder("Marca", 24.dp, 24.dp, 24f, 24f).addPath(
        PathParser().parsePathString(TracoDaMarca).toNodes(),
        stroke = SolidColor(Color.Black), strokeLineWidth = 2.98f,
        strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round, strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round,
    ).build()
    /** O mesmo traço, para desenhar grande ao fundo do painel de entrada. */
    const val TracoDaMarca = "M2.5,18.426 V9.113 A3.912,3.912 0 0 1 10.324,9.113 V16.191 M10.324,9.113 A3.912,3.912 0 0 1 18.147,9.113 V18.799 M14.794,15.446 L18.147,18.799 L21.5,15.446"
    val Link = traco("Link", "M10,14a4.2,4.2 0,0 0,6 .4l3,-3a4.2,4.2 0,0 0,-6 -6l-1.2,1.2M14,10a4.2,4.2 0,0 0,-6 -.4l-3,3a4.2,4.2 0,0 0,6 6l1.2,-1.2")
    val Colar = traco("Colar", "M8.5,5H8a3.2,3.2 0,0 0,-3.2 3.2v8.9a3.2,3.2 0,0 0,3.2 3.2h8a3.2,3.2 0,0 0,3.2 -3.2V8.2A3.2,3.2 0,0 0,16 5h-.5M9.8,3.4h4.4v3.2H9.8zM12,10.4v6M9.4,13.9l2.6,2.6 2.6,-2.6")
    val Baixar = traco("Baixar", "M12,3.5v11.4M7.8,10.9L12,15.1l4.2,-4.2M4.5,15.6v1.5a3.4,3.4 0,0 0,3.4 3.4h8.2a3.4,3.4 0,0 0,3.4 -3.4v-1.5")
    /** Tesoura: baixar só um trecho. */
    val Recortar = traco("Recortar", "M6.4,9.2a2.7,2.7 0,1 0,0 -5.4,2.7 2.7,0 0,0 0,5.4zM6.4,20.2a2.7,2.7 0,1 0,0 -5.4,2.7 2.7,0 0,0 0,5.4zM8.5,8.2L19.5,18.2M8.5,15.8L12,12.6M15,9.9L19.5,5.8")
    val Pasta = traco("Pasta", "M3.6,11.2V7.4a2.9,2.9 0,0 1,2.9 -2.9h2.6c.9,0 1.7,.4 2.2,1.1l.9,1.2h5.3a2.9,2.9 0,0 1,2.9 2.9v6.9a2.9,2.9 0,0 1,-2.9 2.9h-11a2.9,2.9 0,0 1,-2.9 -2.9v-1.4")
    val Filme = traco("Filme", "M20.4,12v3.4a3.4,3.4 0,0 1,-3.4 3.4H7a3.4,3.4 0,0 1,-3.4 -3.4V8.6A3.4,3.4 0,0 1,7 5.2h10a3.4,3.4 0,0 1,3.4 3.4", cheio = "M10.2,9.1v5.8l4.9,-2.9z")
    val Nota = traco("Nota", "M9.2,17.2V6.9l9.6,-2.3v10.3M9.2,17.2a2.7,2.7 0,1 1,-5.4 0,2.7 2.7,0 0,1 5.4,0zM18.8,14.9a2.7,2.7 0,1 1,-5.4 0,2.7 2.7,0 0,1 5.4,0z")
    /** O mosaico de capas, resumido em três peças. */
    val Biblioteca = traco("Biblioteca", "M6.3,4.4h2.6a2.3,2.3 0,0 1,2.3 2.3v10.6a2.3,2.3 0,0 1,-2.3 2.3H6.3A2.3,2.3 0,0 1,4 17.3V6.7A2.3,2.3 0,0 1,6.3 4.4zM16.7,4.4h1.6a2.1,2.1 0,0 1,2.1 2.1v1.8a2.1,2.1 0,0 1,-2.1 2.1h-1.6a2.1,2.1 0,0 1,-2.1 -2.1V6.5a2.1,2.1 0,0 1,2.1 -2.1zM16.7,13.6h1.6a2.1,2.1 0,0 1,2.1 2.1v1.8a2.1,2.1 0,0 1,-2.1 2.1h-1.6a2.1,2.1 0,0 1,-2.1 -2.1v-1.8a2.1,2.1 0,0 1,2.1 -2.1z")
    /** Levar e trazer a biblioteca: importar e exportar. */
    val Transferir = traco("Transferir", "M8,19.5V5M4.3,8.7L8,5l3.7,3.7M16,4.5V19M12.3,15.3L16,19l3.7,-3.7")
    val Renomear = traco("Renomear", "M4.6,19.4l.9,-4.1L15.6,5.2a2.25,2.25 0,0 1,3.2 3.2L8.7,18.5zM13.2,7.6l3.2,3.2")
    /** As camadas ganham ou perdem uma peça: pôr na coleção, tirar dela. */
    val Agrupar = traco("Agrupar", "M10.8,20H7.2a2.8,2.8 0,0 1,-2.8 -2.8v-3.6a2.8,2.8 0,0 1,2.8 -2.8h9.6a2.8,2.8 0,0 1,2.6 1.8M6.6,7.3h10.8M8.9,3.9h6.2M17.4,15v6M14.4,18h6")
    val Separar = traco("Separar", "M10.8,20H7.2a2.8,2.8 0,0 1,-2.8 -2.8v-3.6a2.8,2.8 0,0 1,2.8 -2.8h9.6a2.8,2.8 0,0 1,2.6 1.8M6.6,7.3h10.8M8.9,3.9h6.2M14.4,17.6h6")
    val Exportar = traco("Exportar", "M12,15V3.8M7.8,8L12,3.8l4.2,4.2M4.5,15.6v1.5a3.4,3.4 0,0 0,3.4 3.4h8.2a3.4,3.4 0,0 0,3.4 -3.4v-1.5")
    val Expandir = traco("Expandir", "M6.5,9.5l5.5,5.5 5.5,-5.5")
    val Recolher = traco("Recolher", "M6.5,14.5L12,9l5.5,5.5")
    val Avancar = traco("Avancar", "M9.5,6.5L15,12l-5.5,5.5")
    val Voltar = traco("Voltar", "M19.5,12H4.8M10.6,6.2L4.8,12l5.8,5.8")
    val Topo = traco("Topo", "M12,19.5V4.8M6.2,10.6L12,4.8l5.8,5.8")
    /** Trazer para o app o que já está no aparelho. */
    val Importar = traco("Importar", "M12,5v14M5,12h14")
    val Fechar = traco("Fechar", "M6.5,6.5l11,11M17.5,6.5l-11,11")
    val Visto = traco("Visto", "M5,12.8l4.4,4.4L19,7.4", espessura = 2.2f)
    val Arrastar = traco("Arrastar", "M5,9.5h14M5,14.5h14")
    val Mais = traco("Mais", "M12,5.6v.01M12,12v.01M12,18.4v.01", espessura = 3.2f)
    val Buscar = traco("Buscar", "M17.6,11a6.6,6.6 0,1 1,-3.6 -5.9M15.8,15.8l4.4,4.4")
    /** Do maior para o menor, com o sentido ao lado. */
    val Ordenar = traco("Ordenar", "M4.2,6.8h9.4M4.2,12h6.4M4.2,17.2h3.6M17.2,6.4v11.4M13.6,14.4l3.6,3.6 3.6,-3.6")
    val Ajustes = traco("Ajustes", "M4,8h6.3M15.7,8H20M13,10.7a2.7,2.7 0,1 0,0 -5.4,2.7 2.7,0 0,0 0,5.4zM4,16h2.8M12.2,16H20M9.5,18.7a2.7,2.7 0,1 0,0 -5.4,2.7 2.7,0 0,0 0,5.4z")
    val Sino = traco("Sino", "M6.4,10.1a5.6,5.6 0,0 1,11.2 0v2.6l1.7,3.3H4.7l1.7,-3.3zM9.8,19.3a2.5,2.5 0,0 0,4.4 0")
    val Atualizar = traco("Atualizar", "M19.6,12a7.6,7.6 0,1 1,-2.3 -5.4l2.3,2.3M19.6,4.4v4.5h-4.5")
    val Selecionar = traco("Selecionar", "M4.4,8.4V7.2a2.8,2.8 0,0 1,2.8 -2.8h1.2M15.6,4.4h1.2a2.8,2.8 0,0 1,2.8 2.8v1.2M19.6,15.6v1.2a2.8,2.8 0,0 1,-2.8 2.8h-1.2M8.4,19.6H7.2a2.8,2.8 0,0 1,-2.8 -2.8v-1.2M8.4,12.2l2.5,2.5 4.7,-5")
    val Camadas = traco("Camadas", "M7.2,10.8h9.6a2.8,2.8 0,0 1,2.8 2.8v3.6a2.8,2.8 0,0 1,-2.8 2.8H7.2a2.8,2.8 0,0 1,-2.8 -2.8v-3.6a2.8,2.8 0,0 1,2.8 -2.8zM6.6,7.3h10.8M8.9,3.9h6.2")
    val Info = traco("Info", "M12,3.7a8.3,8.3 0,1 1,-6.4 3M12,11.4v4.8M12,7.9v.01")
    val Aviso = traco("Aviso", "M10.2,4.9L3.6,16.5a2.1,2.1 0,0 0,1.8 3.1h13.2a2.1,2.1 0,0 0,1.8 -3.1L13.8,4.9a2.1,2.1 0,0 0,-3.6 0zM12,9.6v3.6M12,16.3v.01")
    val Reproduzir = traco("Reproduzir", "M8.4,6v12l9.6,-6z", espessura = 2.2f, cheio = "M8.4,6v12l9.6,-6z")
    val Pausa = traco("Pausa", "M8.4,6.6v10.8M15.6,6.6v10.8", espessura = 3.6f)
    val Proxima = traco("Proxima", "M6.6,6.6v10.8l8.2,-5.4zM18,6.4v11.2", cheio = "M6.6,6.6v10.8l8.2,-5.4z")
    val Anterior = traco("Anterior", "M17.4,6.6v10.8l-8.2,-5.4zM6,6.4v11.2", cheio = "M17.4,6.6v10.8l-8.2,-5.4z")
    val Aleatorio = traco("Aleatorio", "M3.8,7h2.3c1.7,0 3.3,.9 4.1,2.4l2.9,5.2A4.7,4.7 0,0 0,17.2 17H20M17.2,14.2L20,17l-2.8,2.8M3.8,17h2.3c1.3,0 2.5,-.5 3.4,-1.4M13.9,8.4A4.7,4.7 0,0 1,17.2 7H20M17.2,4.2L20,7l-2.8,2.8")
    val Repetir = traco("Repetir", "M4.4,11.4V10.2A3.6,3.6 0,0 1,8 6.6h11.2M16.4,3.8l2.8,2.8 -2.8,2.8M19.6,12.6v1.2a3.6,3.6 0,0 1,-3.6 3.6H4.8M7.6,14.6l-2.8,2.8 2.8,2.8")
    val RepetirUm = traco("RepetirUm", "M4.4,11.4V10.2A3.6,3.6 0,0 1,8 6.6h11.2M16.4,3.8l2.8,2.8 -2.8,2.8M19.6,12.6v1.2a3.6,3.6 0,0 1,-3.6 3.6H4.8M7.6,14.6l-2.8,2.8 2.8,2.8M11.2,10.8l1.3,-.9v4.2", espessura = 1.9f)
    val Fila = traco("Fila", "M4.4,6.4h15.2M4.4,12h8.2M4.4,17.6h6", cheio = "M15.4,12.6v6.8l5.2,-3.4z")
    val AdicionarFila = traco("AdicionarFila", "M4.4,6.4h15.2M4.4,12h7.2M4.4,17.6h5M16.8,13.4v7M13.3,16.9h7")
    val TocarASeguir = traco("TocarASeguir", "M4.4,4.6v4.9a3.6,3.6 0,0 0,3.6 3.6h3.4M8.8,10.2l2.9,2.9 -2.9,2.9M15.4,7h4.2M15.4,13.1h4.2M8.8,19.4h10.8")
    val AbrirFora = traco("AbrirFora", "M13.6,4.4h6v6M19.4,4.6L11.4,12.6M9.8,5.4H7.6a3.2,3.2 0,0 0,-3.2 3.2v7.8a3.2,3.2 0,0 0,3.2 3.2h7.8a3.2,3.2 0,0 0,3.2 -3.2v-2.2")
    val Excluir = traco("Excluir", "M4.4,7h15.2M9,6.8V5.8a2.2,2.2 0,0 1,2.2 -2.2h1.6A2.2,2.2 0,0 1,15 5.8v1M6.2,7.2l.8,10.4a2.9,2.9 0,0 0,2.9 2.7h4.2a2.9,2.9 0,0 0,2.9 -2.7l.8,-10.4")
    val Compartilhar = traco("Compartilhar", "M8.3,10.7l7.2,-3.9M8.3,13.3l7.2,3.9M8.6,12a2.5,2.5 0,1 1,-5 0,2.5 2.5,0 0,1 5,0zM20.4,5.6a2.5,2.5 0,1 1,-5 0,2.5 2.5,0 0,1 5,0zM20.4,18.4a2.5,2.5 0,1 1,-5 0,2.5 2.5,0 0,1 5,0z")
    val CirculoVazio = traco("CirculoVazio", "M21,12a9,9 0,1 1,-18 0,9 9,0 0,1 18,0z")
    val Confirmado = vetor("Confirmado", "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM10,17l-5,-5 1.41,-1.41L10,14.17l7.59,-7.59L19,8l-9,9z")
    val Escudo = traco("Escudo", "M12,3.5l6.8,2.5v5.1c0,4.3 -2.8,7.8 -6.8,9.5 -4,-1.7 -6.8,-5.2 -6.8,-9.5V6zM9,11.9l2.2,2.2 3.9,-4.2")
    val Codigo = traco("Codigo", "M8.4,7l-4.8,5 4.8,5M15.6,7l4.8,5 -4.8,5M13.5,4.8l-3,14.4")
    val Documento = traco("Documento", "M13.4,3.7H8.2A3.2,3.2 0,0 0,5 6.9v10.2a3.2,3.2 0,0 0,3.2 3.2h7.6a3.2,3.2 0,0 0,3.2 -3.2V9.3zM13.4,3.9v3.2a2.2,2.2 0,0 0,2.2 2.2h3.2M8.8,13.2h6.4M8.8,16.6h3.6")
    /** Um selo com fita: as licenças dos componentes. */
    val Selo = traco("Selo", "M12,3.6a5.2,5.2 0,1 1,-4.5 2.6M8.7,13.4L7.7,20.4l4.3,-2.5 4.3,2.5 -1,-7")
    val Pessoa = traco("Pessoa", "M15.6,8.2a3.6,3.6 0,1 1,-2.4 -3.4M4.8,19.6c.7,-3.6 3.6,-5.8 7.2,-5.8s6.5,2.2 7.2,5.8")
    val Carro = traco("Carro", "M4.4,16.8v-3.2l1.9,-5.4a2.9,2.9 0,0 1,2.7 -1.9h6a2.9,2.9 0,0 1,2.7 1.9l1.9,5.4v3.2H8.6M5.2,12.4h13.6M5.8,17v2M18.2,17v2M7.8,14.8v.01M16.2,14.8v.01")
    /** Um microfone: a letra da música, para acompanhar cantando. */
    val Letra = traco("Letra", "M15,8.6V6.8a3,3 0,0 0,-6 0v4.6a3,3 0,0 0,6 0M5.9,11.4a6.1,6.1 0,0 0,12.2 0M12,17.6v2.8M9.2,20.4h5.6")
    val Lua = traco("Lua", "M18.9,15.9a7.9,7.9 0,1 1,-9 -11.4a6.7,6.7 0,0 0,9.8 8.4")
    /** Player de vídeo. */
    val Janela = traco("Janela", "M11,18.6H7a3.2,3.2 0,0 1,-3.2 -3.2V8.4A3.2,3.2 0,0 1,7 5.2h10a3.2,3.2 0,0 1,3.2 3.2v2.4", cheio = "M14.4,13.6h5.4a1.4,1.4 0,0 1,1.4 1.4v3.4a1.4,1.4 0,0 1,-1.4 1.4h-5.4a1.4,1.4 0,0 1,-1.4 -1.4v-3.4a1.4,1.4 0,0 1,1.4 -1.4z")
    val Legendas = traco("Legendas", "M20.4,12v3.4a3.4,3.4 0,0 1,-3.4 3.4H7a3.4,3.4 0,0 1,-3.4 -3.4V8.6A3.4,3.4 0,0 1,7 5.2h10a3.4,3.4 0,0 1,3.4 3.4M7.4,11.6h4.2M14.6,11.6h2M7.4,15h2M12.4,15h4.2")
    val Girar = traco("Girar", "M4.6,13V6.2a2.2,2.2 0,0 1,2.2 -2.2h2.6a2.2,2.2 0,0 1,2.2 2.2v2M9.8,12h7.6a2.2,2.2 0,0 1,2.2 2.2v2.6a2.2,2.2 0,0 1,-2.2 2.2H9.8a2.2,2.2 0,0 1,-2.2 -2.2v-2.6A2.2,2.2 0,0 1,9.8 12zM15,4.6a4.6,4.6 0,0 1,4.2 4.2M21,7.2l-1.7,1.8 -1.9,-1.6")
    val Trancar = traco("Trancar", "M8,10.4V8a4,4 0,0 1,8 0v2.4M18.6,13.4v3.4a3,3 0,0 1,-3 3H8.4a3,3 0,0 1,-3 -3v-3.4a3,3 0,0 1,3 -3h7.2M12,14.2v1.8")
    val Destrancar = traco("Destrancar", "M8,10.4V8a4,4 0,0 1,7.6 -1.8M18.6,13.4v3.4a3,3 0,0 1,-3 3H8.4a3,3 0,0 1,-3 -3v-3.4a3,3 0,0 1,3 -3h7.2M12,14.2v1.8")
    val Preencher = traco("Preencher", "M14.4,4.6h2A3,3 0,0 1,19.4 7.6v2M9.6,19.4h-2a3,3 0,0 1,-3 -3v-2M19,5l-5.4,5.4M5,19l5.4,-5.4")
    val Ajustar = traco("Ajustar", "M13.8,5.6v4.6h4.6M10.2,18.4v-4.6H5.6M19.2,4.8l-5,5M4.8,19.2l5,-5")
    val Brilho = traco("Brilho", "M15.9,12a3.9,3.9 0,1 1,-2.4 -3.6M12,3.2v1.4M12,19.4v1.4M3.2,12h1.4M19.4,12h1.4M5.8,5.8l1,1M17.2,17.2l1,1M18.2,5.8l-1,1M6.8,17.2l-1,1")
    val Volume = traco("Volume", "M12,5.4v13.2l-4.4,-3.6H5.8a1.8,1.8 0,0 1,-1.8 -1.8v-2.4a1.8,1.8 0,0 1,1.8 -1.8h1.8zM15.4,9.4a3.8,3.8 0,0 1,0 5.2M18,6.8a7.4,7.4 0,0 1,0 10.4")
    val Mudo = traco("Mudo", "M12,5.4v13.2l-4.4,-3.6H5.8a1.8,1.8 0,0 1,-1.8 -1.8v-2.4a1.8,1.8 0,0 1,1.8 -1.8h1.8zM15.8,9.8l4.4,4.4M20.2,9.8l-4.4,4.4")
    val Adiantar = traco("Adiantar", "M19.4,12a7.4,7.4 0,1 1,-2.2 -5.2l2.4,2.4M19.8,4.6v4.8h-4.8")
    val Retroceder = traco("Retroceder", "M4.6,12a7.4,7.4 0,1 0,2.2 -5.2L4.4,9.2M4.2,4.6v4.8H9")
    val Coracao = traco("Coracao", "M12,19.8C7,16.4 3.6,13.2 3.6,9.2A4.5,4.5 0,0 1,12 7a4.5,4.5 0,0 1,8.4 2.2c0,4 -3.4,7.2 -8.4,10.6z")
    val CoracaoCheio = traco("CoracaoCheio", "M12,19.8C7,16.4 3.6,13.2 3.6,9.2A4.5,4.5 0,0 1,12 7a4.5,4.5 0,0 1,8.4 2.2c0,4 -3.4,7.2 -8.4,10.6z", cheio = "M12,19.8C7,16.4 3.6,13.2 3.6,9.2A4.5,4.5 0,0 1,12 7a4.5,4.5 0,0 1,8.4 2.2c0,4 -3.4,7.2 -8.4,10.6z")
    /** O som de uma música: o que mais toca. */
    val Onda = traco("Onda", "M4,10.4v3.2M8,7v10M12,4.2v15.6M16,8v8M20,10.8v2.4")

    /**
     * O gesto da logo em todos os ícones: linha única de pontas redondas, com uma
     * abertura no contorno. [cheio] é a parte maciça (o triângulo de reproduzir).
     */
    private fun traco(nome: String, caminho: String, espessura: Float = 2f, cheio: String? = null) =
        ImageVector.Builder(nome, 24.dp, 24.dp, 24f, 24f).apply {
            if (cheio != null) addPath(PathParser().parsePathString(cheio).toNodes(), fill = SolidColor(Color.Black))
            addPath(
                PathParser().parsePathString(caminho).toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = espessura,
                strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round, strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round,
            )
        }.build()

    private fun vetor(nome: String, caminho: String) = ImageVector.Builder(nome, 24.dp, 24.dp, 24f, 24f)
        .addPath(PathParser().parsePathString(caminho).toNodes(), fill = SolidColor(Color.Black))
        .build()
}
