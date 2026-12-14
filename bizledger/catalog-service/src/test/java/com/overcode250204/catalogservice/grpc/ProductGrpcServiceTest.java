package com.overcode250204.catalogservice.grpc;

import com.overcode250204.catalogservice.entity.Product;
import com.overcode250204.catalogservice.repository.ProductRepository;
import com.overcode250204.common.grpc.ProductRequest;
import com.overcode250204.common.grpc.ProductResponse;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProductGrpcServiceTest {
    @Test
    void returnsOnlyTenantScopedProductDetails() {
        ProductRepository repository = mock(ProductRepository.class);
        UUID productId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        Product product = Product.builder()
                .id(productId)
                .tenantId(tenantId)
                .sku("SKU-1")
                .name("Widget")
                .price(new BigDecimal("12.50"))
                .active(true)
                .build();
        when(repository.findByIdAndTenantId(productId, tenantId)).thenReturn(Optional.of(product));
        CapturingObserver<ProductResponse> observer = new CapturingObserver<>();

        new ProductGrpcService(repository).getProductInfo(ProductRequest.newBuilder()
                .setProductId(productId.toString())
                .setTenantId(tenantId.toString())
                .build(), observer);

        assertEquals(productId.toString(), observer.value.get().getProductId());
        assertEquals("SKU-1", observer.value.get().getSku());
        assertEquals(12.5, observer.value.get().getPrice());
        assertEquals(true, observer.value.get().getActive());
        assertEquals(true, observer.completed.get());
        assertNull(observer.error.get());
        verify(repository).findByIdAndTenantId(productId, tenantId);
    }

    @Test
    void returnsNotFoundWhenProductDoesNotBelongToTenant() {
        ProductRepository repository = mock(ProductRepository.class);
        UUID productId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        when(repository.findByIdAndTenantId(productId, tenantId)).thenReturn(Optional.empty());
        CapturingObserver<ProductResponse> observer = new CapturingObserver<>();

        new ProductGrpcService(repository).getProductInfo(ProductRequest.newBuilder()
                .setProductId(productId.toString())
                .setTenantId(tenantId.toString())
                .build(), observer);

        assertEquals(Status.Code.NOT_FOUND, Status.fromThrowable(observer.error.get()).getCode());
        assertNull(observer.value.get());
    }

    private static final class CapturingObserver<T> implements StreamObserver<T> {
        private final AtomicReference<T> value = new AtomicReference<>();
        private final AtomicReference<Throwable> error = new AtomicReference<>();
        private final AtomicBoolean completed = new AtomicBoolean();

        @Override
        public void onNext(T value) {
            this.value.set(value);
        }

        @Override
        public void onError(Throwable error) {
            this.error.set(error);
        }

        @Override
        public void onCompleted() {
            completed.set(true);
        }
    }
}
