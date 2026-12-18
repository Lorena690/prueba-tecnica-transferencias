package co.cordillera.transferencias;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Lanza N tareas a la vez (con una compuerta de salida) para provocar condiciones de carrera reales. */
final class EjecutorParalelo {

    interface Tarea<T> {
        T ejecutar(int indice) throws Exception;
    }

    private EjecutorParalelo() {
    }

    static <T> List<T> correr(int n, Tarea<T> tarea) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(n);
        try {
            CountDownLatch salida = new CountDownLatch(1);
            List<Future<T>> futuros = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                final int indice = i;
                futuros.add(pool.submit(() -> {
                    salida.await();
                    return tarea.ejecutar(indice);
                }));
            }
            salida.countDown();
            List<T> resultados = new ArrayList<>();
            for (Future<T> f : futuros) {
                resultados.add(f.get());
            }
            return resultados;
        } finally {
            pool.shutdownNow();
        }
    }
}
