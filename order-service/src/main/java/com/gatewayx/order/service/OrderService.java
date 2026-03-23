package com.gatewayx.order.service;

import com.gatewayx.common.exception.BusinessException;
import com.gatewayx.common.exception.ErrorCode;
import com.gatewayx.order.dto.OrderRequest;
import com.gatewayx.order.dto.OrderResponse;
import com.gatewayx.order.entity.Order;
import com.gatewayx.order.repository.OrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class OrderService {

    private final OrderRepository orderRepository;

    public OrderService(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    public List<OrderResponse> findAll() {
        return orderRepository.findAll().stream().map(OrderResponse::from).toList();
    }

    public OrderResponse findById(Long id) {
        return orderRepository.findById(id)
                .map(OrderResponse::from)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "Order not found: " + id));
    }

    @Transactional
    public OrderResponse create(OrderRequest request) {
        Order order = new Order();
        order.setProductName(request.productName());
        order.setQuantity(request.quantity());
        order.setPrice(request.price());
        return OrderResponse.from(orderRepository.save(order));
    }
}
