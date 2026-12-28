package com.example.listener

import com.example.data.MonitoredApp

object PacotesMonitorados {

  /**
   * Pacotes que o serviço captura. O próprio app nunca entra, mesmo se estiver na lista: os avisos
   * dele citam valores e seriam capturados como novos movimentos.
   */
  fun ativos(apps: List<MonitoredApp>, pacoteProprio: String): Set<String> =
    apps.filter { it.ativo && it.pacote != pacoteProprio }.map { it.pacote }.toSet()
}
