package br.com.oficina.executionservice.shared.exception;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.http.HttpMethod;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GlobalExceptionHandlerTest {
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/catalog/parts");

    @Test
    void businessExceptionShouldKeepStatusMessageAndDetails() {
        var response = handler.handleBusiness(new BusinessException("Estoque insuficiente", HttpStatus.UNPROCESSABLE_CONTENT,
                Map.of("partId", "part-filtro")), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
        var body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.message()).isEqualTo("Estoque insuficiente");
        assertThat(body.path()).isEqualTo("/api/catalog/parts");
        assertThat(body.details()).containsEntry("partId", "part-filtro");
    }

    @Test
    void businessExceptionWithoutDetailsShouldHaveEmptyDetails() {
        var response = handler.handleBusiness(new BusinessException("Não encontrado", HttpStatus.NOT_FOUND), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().details()).isEmpty();
    }

    @Test
    void beanValidationErrorsShouldListFields() throws Exception {
        var binding = new BeanPropertyBindingResult(new Object(), "request");
        binding.addError(new FieldError("request", "name", "não pode ser vazio"));
        var parameter = new MethodParameter(GlobalExceptionHandlerTest.class.getDeclaredMethod("sample", String.class), 0);

        var response = handler.handleValidation(new MethodArgumentNotValidException(parameter, binding), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().details()).containsEntry("name", "não pode ser vazio");
    }

    @Test
    @SuppressWarnings("unchecked")
    void constraintViolationsShouldListProperties() {
        ConstraintViolation<Object> violation = mock(ConstraintViolation.class);
        var path = mock(Path.class);
        when(path.toString()).thenReturn("quantity");
        when(violation.getPropertyPath()).thenReturn(path);
        when(violation.getMessage()).thenReturn("deve ser maior que 0");

        var response = handler.handleConstraintViolation(new ConstraintViolationException(Set.of(violation)), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().details()).containsEntry("quantity", "deve ser maior que 0");
    }

    @Test
    void unreadableBodyShouldBeBadRequest() {
        var ex = new HttpMessageNotReadableException("json inválido", new ServletServerHttpRequest(request));

        var response = handler.handleUnreadableBody(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void unknownRouteShouldBeNotFound() {
        var response = handler.handleNotFound(new NoResourceFoundException(HttpMethod.GET, "/api/nada", "api/nada"), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void unexpectedErrorShouldBeInternalServerErrorWithoutLeakingMessage() {
        var response = handler.handleGeneric(new IllegalStateException("detalhe interno"), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().message()).doesNotContain("detalhe interno");
    }

    @SuppressWarnings("unused")
    private void sample(String name) {
        // só para criar o MethodParameter do teste de validação
    }
}
