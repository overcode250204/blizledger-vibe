package com.overcode250204.catalogservice.grpc;

import com.overcode250204.catalogservice.repository.ProductRepository;
import com.overcode250204.common.grpc.ProductGrpcServiceGrpc;
import com.overcode250204.common.grpc.ProductRequest;
import com.overcode250204.common.grpc.ProductResponse;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import net.devh.boot.grpc.server.service.GrpcService;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@GrpcService
public class ProductGrpcService extends ProductGrpcServiceGrpc.ProductGrpcServiceImplBase {
    private final ProductRepository productRepository;

    public ProductGrpcService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public void getProductInfo(ProductRequest request, StreamObserver<ProductResponse> responseObserver) {
        UUID tenantId;
        UUID productId;
        try {
            tenantId = UUID.fromString(request.getTenantId());
            productId = UUID.fromString(request.getProductId());
        } catch (IllegalArgumentException exception) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("tenant_id and product_id must be UUIDs")
                    .asRuntimeException());
            return;
        }

        productRepository.findByIdAndTenantId(productId, tenantId).ifPresentOrElse(product -> {
            responseObserver.onNext(ProductResponse.newBuilder()
                    .setProductId(product.getId().toString())
                    .setSku(product.getSku())
                    .setName(product.getName())
                    .setPrice(product.getPrice().doubleValue())
                    .setActive(product.isActive())
                    .build());
            responseObserver.onCompleted();
        }, () -> responseObserver.onError(Status.NOT_FOUND
                .withDescription("Product was not found for the requested tenant")
                .asRuntimeException()));
    }
}
