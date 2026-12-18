import { Component } from '@angular/core';
import { NuevaTransferencia } from './nueva-transferencia/nueva-transferencia';

@Component({
  selector: 'app-root',
  imports: [NuevaTransferencia],
  template: `
    <a class="saltar" href="#contenido">Saltar al contenido</a>
    <header class="cabecera"><p class="marca">Banco Cordillera</p></header>
    <main id="contenido" tabindex="-1"><app-nueva-transferencia /></main>
  `,
})
export class App {}
