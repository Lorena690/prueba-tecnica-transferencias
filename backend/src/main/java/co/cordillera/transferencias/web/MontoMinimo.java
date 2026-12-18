package co.cordillera.transferencias.web;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.math.BigDecimal;

/** El monto (cadena) debe ser al menos 1.000,00. Si el formato es inválido lo reporta @Pattern, no esta regla. */
@Documented
@Constraint(validatedBy = MontoMinimo.Validador.class)
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
public @interface MontoMinimo {

    BigDecimal MINIMO = new BigDecimal("1000.00");

    String message() default "El monto mínimo por transferencia es 1000.00";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validador implements ConstraintValidator<MontoMinimo, String> {
        @Override
        public boolean isValid(String valor, ConstraintValidatorContext contexto) {
            if (valor == null || !SolicitudTransferencia.PATRON_MONTO.matcher(valor).matches()) {
                return true;
            }
            return new BigDecimal(valor).compareTo(MINIMO) >= 0;
        }
    }
}
