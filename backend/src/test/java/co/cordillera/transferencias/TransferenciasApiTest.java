package co.cordillera.transferencias;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TransferenciasApiTest extends PruebaBase {

    @Nested
    @DisplayName("Camino feliz")
    class CaminoFeliz {

        @Test
        @DisplayName("Crea una transferencia PENDIENTE con el contrato de respuesta (201)")
        void crea() throws Exception {
            transferir("C-1001", UUID.randomUUID().toString(), cuerpo(CUENTA_ORIGEN, "CI-01", "250000.50", "Arriendo marzo"))
                    .andExpect(status().isCreated())
                    .andExpect(header().string("Idempotent-Replayed", "false"))
                    .andExpect(jsonPath("$.id").value(startsWith("T-")))
                    .andExpect(jsonPath("$.estado").value("PENDIENTE"))
                    .andExpect(jsonPath("$.monto").value("250000.50"))
                    .andExpect(jsonPath("$.topeDisponible").value("249999.50"))
                    .andExpect(jsonPath("$.creadaEn").value("2026-03-10T15:00:00Z"));
            assertEquals(5, contarTransferencias());
        }

        @Test
        @DisplayName("Normaliza el monto a 2 decimales: '1000' se guarda y responde como '1000.00'")
        void normalizaMonto() throws Exception {
            transferirC1001("1000")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.monto").value("1000.00"));
        }

        @Test
        @DisplayName("Acepta tildes, ñ y números en la descripción")
        void descripcionConTildes() throws Exception {
            transferir("C-1001", UUID.randomUUID().toString(), cuerpo(CUENTA_ORIGEN, "CI-02", "5000.00", "Mamá cumpleaños 60 ñandú"))
                    .andExpect(status().isCreated());
        }
    }

    @Nested
    @DisplayName("Validación de datos (400)")
    class Validacion {

        @Test
        @DisplayName("Mínimo 1.000,00: 999.99 se rechaza y 1000.00 se acepta")
        void montoMinimo() throws Exception {
            transferirC1001("999.99")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.codigo").value("DATOS_INVALIDOS"))
                    .andExpect(jsonPath("$.errores[0].campo").value("monto"))
                    .andExpect(jsonPath("$.errores[0].motivo").value(containsString("1000.00")));
            transferirC1001("1000.00").andExpect(status().isCreated());
            assertEquals(5, contarTransferencias());
        }

        @ParameterizedTest(name = "monto \"{0}\" es inválido")
        @ValueSource(strings = {"1.250.000,50", "1250000,50", "1250000.505", "-5000", "abc", "", "12345678901",
                "1e6", "1250000.", ".50", " 5000.00", "0"})
        void formatosInvalidos(String monto) throws Exception {
            transferirC1001(monto)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errores[0].campo").value("monto"));
            assertEquals(4, contarTransferencias());
        }

        @Test
        @DisplayName("Monto con 10 dígitos enteros cabe en el formato (y luego lo frena el tope, no el formato)")
        void diezDigitos() throws Exception {
            transferirC1001("9999999999.99")
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.codigo").value("TOPE_EXCEDIDO"));
        }

        @Test
        @DisplayName("Descripción: máximo 30 caracteres y solo letras, números y espacios")
        void descripcion() throws Exception {
            String de30 = "a".repeat(30);
            transferir("C-1001", UUID.randomUUID().toString(), cuerpo(CUENTA_ORIGEN, "CI-01", "5000.00", de30))
                    .andExpect(status().isCreated());
            transferir("C-1001", UUID.randomUUID().toString(), cuerpo(CUENTA_ORIGEN, "CI-01", "5000.00", de30 + "a"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errores[0].campo").value("descripcion"));
            for (String mala : new String[] {"Hola!", "a;b", "<script>", "Pago-1", "a\\nb"}) {
                transferir("C-1001", UUID.randomUUID().toString(), cuerpo(CUENTA_ORIGEN, "CI-01", "5000.00", mala))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.errores[0].campo").value("descripcion"));
            }
        }

        @Test
        @DisplayName("Lista todos los campos inválidos a la vez")
        void variosCampos() throws Exception {
            transferir("C-1001", UUID.randomUUID().toString(), cuerpo("xx", "CI-01", "abc", "Hola!"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errores.length()").value(3));
        }

        @ParameterizedTest(name = "Idempotency-Key \"{0}\" es inválida")
        @ValueSource(strings = {"no-es-uuid", "123", "7f3a91c2"})
        void claveInvalida(String clave) throws Exception {
            transferir("C-1001", clave, cuerpo(CUENTA_ORIGEN, "CI-01", "5000.00", null))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errores[0].campo").value("Idempotency-Key"));
        }

        @Test
        @DisplayName("Sin Idempotency-Key: 400. Sin X-Cliente-Id: 401")
        void encabezadosFaltantes() throws Exception {
            transferir("C-1001", null, cuerpo(CUENTA_ORIGEN, "CI-01", "5000.00", null)).andExpect(status().isBadRequest());
            transferir(null, UUID.randomUUID().toString(), cuerpo(CUENTA_ORIGEN, "CI-01", "5000.00", null))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("JSON mal formado: 400")
        void jsonMalo() throws Exception {
            transferir("C-1001", UUID.randomUUID().toString(), "{no es json").andExpect(status().isBadRequest());
        }
    }

    @Nested
    @DisplayName("Cuenta inscrita (404 / 409)")
    class CuentaDestino {

        @Test
        @DisplayName("Cuenta de OTRO cliente: 404 (igual que inexistente, para no revelar que existe)")
        void cuentaAjena() throws Exception {
            transferir("C-1001", UUID.randomUUID().toString(), cuerpo(CUENTA_ORIGEN, "CI-04", "5000.00", null))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.codigo").value("CUENTA_NO_ENCONTRADA"));
        }

        @Test
        @DisplayName("Cuenta inexistente: 404")
        void inexistente() throws Exception {
            transferir("C-1001", UUID.randomUUID().toString(), cuerpo(CUENTA_ORIGEN, "CI-99", "5000.00", null))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("Cuenta BLOQUEADA: 409")
        void bloqueada() throws Exception {
            transferir("C-1001", UUID.randomUUID().toString(), cuerpo(CUENTA_ORIGEN, "CI-03", "5000.00", null))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.codigo").value("CUENTA_BLOQUEADA"));
            assertEquals(4, contarTransferencias());
        }
    }

    @Nested
    @DisplayName("Tope diario (422)")
    class Tope {

        @Test
        @DisplayName("500000.01 supera el tope disponible (500000.00): 422 con topeDisponible")
        void unCentavoDeMas() throws Exception {
            transferirC1001("500000.01")
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.codigo").value("TOPE_EXCEDIDO"))
                    .andExpect(jsonPath("$.topeDisponible").value("500000.00"));
            assertEquals(4, contarTransferencias());
        }

        @Test
        @DisplayName("Exactamente el tope disponible se acepta y deja el tope en 0.00; después, todo se rechaza")
        void exactoYAgotado() throws Exception {
            transferirC1001("500000.00")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.topeDisponible").value("0.00"));
            transferirC1001("1000.00")
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.topeDisponible").value("0.00"));
        }

        @Test
        @DisplayName("El tope suma todas las cuentas de origen del cliente")
        void variasCuentasDeOrigen() throws Exception {
            transferir("C-1001", UUID.randomUUID().toString(), cuerpo("AH-55120034", "CI-01", "250000.00", null))
                    .andExpect(status().isCreated());
            transferir("C-1001", UUID.randomUUID().toString(), cuerpo("CC-11112222", "CI-02", "250000.00", null))
                    .andExpect(status().isCreated());
            transferir("C-1001", UUID.randomUUID().toString(), cuerpo("AH-55120034", "CI-01", "1000.00", null))
                    .andExpect(status().isUnprocessableEntity());
        }

        @Test
        @DisplayName("Las RECHAZADAS no suman: al rechazar una PENDIENTE el tope se libera")
        void rechazadasNoSuman() throws Exception {
            jdbc.update("update transferencia set estado = 'RECHAZADA' where id = 'T-9002'");
            try {
                listar("C-1001").andExpect(jsonPath("$.topeDisponible").value("3000000.00"));
                transferirC1001("3000000.00").andExpect(status().isCreated());
            } finally {
                jdbc.update("update transferencia set estado = 'PENDIENTE' where id = 'T-9002'");
            }
        }

        @Test
        @DisplayName("Día nuevo en Colombia: el tope vuelve a 3.000.000,00")
        void diaNuevo() throws Exception {
            reloj.fijar("2026-03-11T05:00:00Z"); // 00:00:00 del 11 de marzo en Colombia
            transferirC1001("3000000.00").andExpect(status().isCreated());
            transferirC1001("1000.00").andExpect(status().isUnprocessableEntity());
        }

        @Test
        @DisplayName("El tope de un cliente no afecta a otro")
        void aislamientoEntreClientes() throws Exception {
            transferirC1001("500000.00").andExpect(status().isCreated());
            transferir("C-2002", UUID.randomUUID().toString(), cuerpo("AH-77013390", "CI-04", "2600000.00", null))
                    .andExpect(status().isCreated());
        }
    }

    @Nested
    @DisplayName("Idempotencia")
    class Idempotencia {

        @Test
        @DisplayName("Misma clave y mismo cuerpo: 200 con la respuesta original y sin crear otra transferencia")
        void repeticion() throws Exception {
            String clave = UUID.randomUUID().toString();
            String cuerpo = cuerpo(CUENTA_ORIGEN, "CI-01", "300000.00", "Arriendo");
            String primera = transferir("C-1001", clave, cuerpo).andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString();
            reloj.fijar("2026-03-10T15:05:00Z"); // aunque pase el tiempo, la respuesta es la original
            String segunda = transferir("C-1001", clave, cuerpo)
                    .andExpect(status().isOk())
                    .andExpect(header().string("Idempotent-Replayed", "true"))
                    .andReturn().getResponse().getContentAsString();
            assertEquals(primera, segunda);
            assertEquals(5, contarTransferencias());
        }

        @Test
        @DisplayName("Repetir devuelve lo original aunque hoy el tope ya esté agotado (el caso L25 del incidente)")
        void repeticionConTopeAgotado() throws Exception {
            String clave = UUID.randomUUID().toString();
            String cuerpo = cuerpo(CUENTA_ORIGEN, "CI-01", "500000.00", null);
            transferir("C-1001", clave, cuerpo).andExpect(status().isCreated());
            transferir("C-1001", clave, cuerpo)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.topeDisponible").value("0.00"));
        }

        @Test
        @DisplayName("Misma clave con otro cuerpo: 422 CLAVE_REUTILIZADA y no se crea nada")
        void claveReutilizada() throws Exception {
            String clave = UUID.randomUUID().toString();
            transferir("C-1001", clave, cuerpo(CUENTA_ORIGEN, "CI-01", "10000.00", null)).andExpect(status().isCreated());
            transferir("C-1001", clave, cuerpo(CUENTA_ORIGEN, "CI-01", "20000.00", null))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.codigo").value("CLAVE_REUTILIZADA"));
            transferir("C-1001", clave, cuerpo(CUENTA_ORIGEN, "CI-02", "10000.00", null))
                    .andExpect(status().isUnprocessableEntity());
            assertEquals(5, contarTransferencias());
        }

        @Test
        @DisplayName("La clave es por cliente: otro cliente puede usar el mismo UUID")
        void clavePorCliente() throws Exception {
            String clave = UUID.randomUUID().toString();
            transferir("C-1001", clave, cuerpo(CUENTA_ORIGEN, "CI-01", "10000.00", null)).andExpect(status().isCreated());
            transferir("C-2002", clave, cuerpo("AH-77013390", "CI-04", "10000.00", null)).andExpect(status().isCreated());
        }

        @Test
        @DisplayName("Un reintento de una solicitud rechazada se vuelve a evaluar (no queda 'cacheado' el rechazo)")
        void rechazoNoSeGuarda() throws Exception {
            String clave = UUID.randomUUID().toString();
            String cuerpo = cuerpo(CUENTA_ORIGEN, "CI-01", "600000.00", null);
            transferir("C-1001", clave, cuerpo).andExpect(status().isUnprocessableEntity());
            reloj.fijar("2026-03-11T05:00:00Z"); // día nuevo: ahora sí cabe
            transferir("C-1001", clave, cuerpo).andExpect(status().isCreated());
        }

        @Test
        @DisplayName("Los datos semilla participan: repetir la clave de T-9004 devuelve T-9004 (el hash SQL = el hash Java)")
        void claveDeLaSemilla() throws Exception {
            transferir("C-2002", "1a2b3c4d-5e6f-4071-8293-a4b5c6d7e804", cuerpo("AH-77013390", "CI-04", "400000.00", "Factura 118"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value("T-9004"))
                    .andExpect(jsonPath("$.estado").value("APLICADA"))
                    .andExpect(jsonPath("$.topeDisponible").value("2600000.00"));
        }

        @Test
        @DisplayName("Sin capacidad máxima: tras 10.500 transferencias de otros, la clave inicial sigue protegida (el fallo del incidente)")
        void sinExpulsion() throws Exception {
            String clave = UUID.randomUUID().toString();
            String cuerpo = cuerpo(CUENTA_ORIGEN, "CI-01", "10000.00", null);
            String idOriginal = transferir("C-1001", clave, cuerpo).andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString();

            // El almacén en memoria del servicio antiguo (LRU de 10.000) habría expulsado la clave.
            jdbc.update("""
                    insert into transferencia (id, cliente_id, cuenta_origen, cuenta_inscrita_id, monto, estado,
                                               clave_idempotencia, hash_solicitud, creada_en)
                    select 'T-X' || n, 'C-2002', 'AH-77013390', 'CI-04', 1000.00, 'RECHAZADA',
                           gen_random_uuid(), 'x', '2026-03-10T15:00:00Z'
                    from generate_series(1, 10500) n""");

            transferir("C-1001", clave, cuerpo).andExpect(status().isOk());
            assertEquals(10500 + 5, contarTransferencias());
        }
    }

    @Nested
    @DisplayName("Concurrencia")
    class Concurrencia {

        @Test
        @DisplayName("20 solicitudes simultáneas con la MISMA clave crean exactamente una transferencia")
        void mismaClaveEnParalelo() throws Exception {
            String clave = UUID.randomUUID().toString();
            String cuerpo = cuerpo(CUENTA_ORIGEN, "CI-01", "100000.00", null);
            var resultados = EjecutorParalelo.correr(20, i -> transferir("C-1001", clave, cuerpo).andReturn().getResponse());

            long creadas = resultados.stream().filter(r -> r.getStatus() == 201).count();
            long repetidas = resultados.stream().filter(r -> r.getStatus() == 200).count();
            assertEquals(1, creadas, "exactamente una 201");
            assertEquals(19, repetidas, "las demás, 200 con la respuesta original");
            assertEquals(5, contarTransferencias());
        }

        @Test
        @DisplayName("10 solicitudes simultáneas de 100.000 con tope 500.000: exactamente 5 pasan, 5 reciben 422")
        void tope_noSeExcedeEnParalelo() throws Exception {
            var resultados = EjecutorParalelo.correr(10, i -> transferirC1001("100000.00").andReturn().getResponse());

            assertEquals(5, resultados.stream().filter(r -> r.getStatus() == 201).count());
            assertEquals(5, resultados.stream().filter(r -> r.getStatus() == 422).count());
            listar("C-1001").andExpect(jsonPath("$.topeDisponible").value("0.00"));
        }
    }

    @Test
    @DisplayName("Ninguna respuesta ni error expone el número completo de una cuenta")
    void sinNumerosEnRespuestas() throws Exception {
        for (var r : new org.springframework.test.web.servlet.ResultActions[] {
                transferirC1001("5000.00"),
                transferir("C-1001", UUID.randomUUID().toString(), cuerpo(CUENTA_ORIGEN, "CI-03", "5000.00", null)),
                transferir("C-1001", UUID.randomUUID().toString(), cuerpo(CUENTA_ORIGEN, "CI-04", "5000.00", null))}) {
            r.andExpect(content().string(not(containsString("0012004821"))))
                    .andExpect(content().string(not(containsString("4410093355"))))
                    .andExpect(content().string(not(containsString("0098112460"))));
        }
    }
}
