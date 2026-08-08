package com.payments.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.payments.domain.WebhookEndpoint;
import com.payments.dto.request.RegisterWebhookEndpointRequest;
import com.payments.dto.response.WebhookEndpointResponse;
import com.payments.exception.InvalidRequestException;
import com.payments.repository.WebhookEndpointRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WebhookEndpointServiceTest {

    @Mock
    private WebhookEndpointRepository webhookEndpointRepository;

    @InjectMocks
    private WebhookEndpointService webhookEndpointService;

    @Test
    void registersEndpointWithGeneratedSecret() {
        when(webhookEndpointRepository.save(any(WebhookEndpoint.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        WebhookEndpointResponse response = webhookEndpointService.register(
                new RegisterWebhookEndpointRequest(
                        "https://merchant.example/webhooks", List.of("charge.succeeded")));

        assertEquals("https://merchant.example/webhooks", response.url());
        assertEquals(List.of("charge.succeeded"), response.enabledEvents());
        verify(webhookEndpointRepository).save(any(WebhookEndpoint.class));
    }

    @Test
    void rejectsNonHttpUrl() {
        assertThrows(InvalidRequestException.class, () -> webhookEndpointService.register(
                new RegisterWebhookEndpointRequest("ftp://merchant.example/webhooks", List.of("*"))));
    }

    @Test
    void deactivatesExistingEndpoint() {
        UUID id = UUID.randomUUID();
        WebhookEndpoint endpoint = WebhookEndpoint.create(
                "https://merchant.example/webhooks", "secret", List.of("*"));
        when(webhookEndpointRepository.findById(id)).thenReturn(Optional.of(endpoint));

        webhookEndpointService.deactivate(id);

        assertEquals(false, endpoint.getActive());
        verify(webhookEndpointRepository).save(endpoint);
    }
}
