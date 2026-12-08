package com.maker.website.orders;

import com.maker.website.machines.MachineEntity;
import com.maker.website.machines.MachineRepository;
import com.maker.website.machines.enums.MachineStatusENUM;
import com.maker.website.orders.dtos.ProductionOrderFileDTO;
import com.maker.website.orders.dtos.ProductionOrderResponseDTO;
import com.maker.website.orders.dtos.ReviewProductionOrderDTO;
import com.maker.website.users.UserService;
import com.maker.website.users.enums.UserRoleENUM;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ProductionOrderService {

    private static final long MAX_FILE_SIZE_BYTES = 100L * 1024 * 1024;

    private final ProductionOrderRepository productionOrderRepository;
    private final MachineRepository machineRepository;
    private final UserService userService;

    @Transactional(readOnly = true)
    public List<ProductionOrderResponseDTO> getMyOrders(Long requesterId) {
        return productionOrderRepository.findAllByRequesterIdOrderByCreatedAtDesc(requesterId)
                .stream().map(ProductionOrderResponseDTO::new).toList();
    }

    @Transactional(readOnly = true)
    public List<ProductionOrderResponseDTO> getAllOrders() {
        return productionOrderRepository.findAllByOrderByCreatedAtDesc()
                .stream().map(ProductionOrderResponseDTO::new).toList();
    }

    @Transactional
    public ProductionOrderResponseDTO createOrder(
            Long requesterId,
            ProductionOrderTypeENUM type,
            Long machineId,
            String notes,
            String dimensions,
            MultipartFile file
    ) throws IOException {
        return createOrder(requesterId, type, machineId, notes, dimensions, file, true);
    }

    @Transactional
    public ProductionOrderResponseDTO createOrder(
            Long requesterId,
            ProductionOrderTypeENUM type,
            Long machineId,
            String notes,
            String dimensions,
            MultipartFile file,
            boolean termsAccepted
    ) throws IOException {
        if (!termsAccepted) {
            throw new IllegalArgumentException("You must accept the laboratory rules and terms of responsibility.");
        }
        validateRequest(type, machineId, notes, dimensions, file);
        var requester = userService.findActiveUserById(requesterId);

        MachineEntity machine = null;
        if (type == ProductionOrderTypeENUM.THREE_D_PRINTING) {
            machine = machineRepository.findByIdAndStatusNot(machineId, MachineStatusENUM.UNUSABLE)
                    .orElseThrow(() -> new IllegalArgumentException("3D printer not found."));
            if (!isThreeDPrinter(machine.getType())) {
                throw new IllegalArgumentException("The selected machine is not a 3D printer.");
            }
            if (machine.getStatus() != MachineStatusENUM.AVAILABLE
                    && machine.getStatus() != MachineStatusENUM.FUNCTIONAL) {
                throw new IllegalArgumentException("The selected 3D printer is not available.");
            }
        }

        String fileName = sanitizeFileName(file.getOriginalFilename());
        String contentType = file.getContentType() == null || file.getContentType().isBlank()
                ? "application/octet-stream"
                : file.getContentType();
        if (contentType.length() > 255) {
            contentType = "application/octet-stream";
        }

        ProductionOrderEntity order = new ProductionOrderEntity();
        order.setRequester(requester);
        order.setType(type);
        order.setMachine(machine);
        order.setFileName(fileName);
        order.setContentType(contentType);
        order.setFileSize(file.getSize());
        order.setFileData(file.getBytes());
        order.setNotes(notes == null ? "" : notes.trim());
        order.setDimensions(dimensions.trim());
        order.setStatus(ProductionOrderStatusENUM.PENDING);
        order.setTermsAcceptedAt(LocalDateTime.now());
        return new ProductionOrderResponseDTO(productionOrderRepository.save(order));
    }

    @Transactional
    public ProductionOrderResponseDTO reviewOrder(Long id, ReviewProductionOrderDTO review) {
        validateReview(review);
        ProductionOrderEntity order = productionOrderRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new IllegalArgumentException("Production order not found."));
        if (order.getStatus() != ProductionOrderStatusENUM.PENDING) {
            throw new IllegalArgumentException("Only pending production orders can be reviewed.");
        }
        order.setStatus(review.status());
        order.setAdminNotes(review.adminNotes() == null || review.adminNotes().isBlank()
                ? null
                : review.adminNotes().trim());
        return new ProductionOrderResponseDTO(productionOrderRepository.save(order));
    }

    @Transactional
    public ProductionOrderResponseDTO reviewOrder(Long id, ReviewProductionOrderDTO review, Long authenticatedId) {
        requireAdmin(authenticatedId);
        return reviewOrder(id, review);
    }

    @Transactional
    public ProductionOrderResponseDTO updateEstimatedCompletion(
            Long id,
            LocalDateTime estimatedCompletionAt,
            Long authenticatedId
    ) {
        requireAdmin(authenticatedId);
        if (estimatedCompletionAt == null) {
            throw new IllegalArgumentException("Estimated completion date is required.");
        }
        ProductionOrderEntity order = findOrderForUpdate(id);
        validateThreeDPrintingOrder(order);
        order.setEstimatedCompletionAt(estimatedCompletionAt);
        return new ProductionOrderResponseDTO(productionOrderRepository.save(order));
    }

    @Transactional
    public ProductionOrderResponseDTO clearEstimatedCompletion(Long id, Long authenticatedId) {
        requireAdmin(authenticatedId);
        ProductionOrderEntity order = findOrderForUpdate(id);
        validateThreeDPrintingOrder(order);
        order.setEstimatedCompletionAt(null);
        return new ProductionOrderResponseDTO(productionOrderRepository.save(order));
    }

    @Transactional
    public ProductionOrderResponseDTO addComment(Long id, Long authenticatedId, String message) {
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("Comment message is required.");
        }
        String normalizedMessage = message.trim();
        if (normalizedMessage.length() > 2000) {
            throw new IllegalArgumentException("Comment message must contain at most 2000 characters.");
        }

        var author = userService.findActiveUserById(authenticatedId);
        ProductionOrderEntity order = findOrderForUpdate(id);
        boolean isAdmin = author.getRole() == UserRoleENUM.ADMIN;
        if (!isAdmin && (!order.getRequester().getId().equals(authenticatedId)
                || order.getStatus() == ProductionOrderStatusENUM.REJECTED)) {
            throw new AccessDeniedException("Only the requester can comment on their open orders.");
        }

        ProductionOrderCommentEntity comment = new ProductionOrderCommentEntity();
        comment.setAuthor(author);
        comment.setMessage(normalizedMessage);
        order.addComment(comment);
        return new ProductionOrderResponseDTO(productionOrderRepository.save(order));
    }

    @Transactional(readOnly = true)
    public ProductionOrderFileDTO getFile(Long id, Long requesterId, boolean isAdmin) {
        ProductionOrderEntity order = productionOrderRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Production order not found."));
        if (!isAdmin && !order.getRequester().getId().equals(requesterId)) {
            throw new AccessDeniedException("Only the requester or an administrator can download this file.");
        }
        return new ProductionOrderFileDTO(order.getFileName(), order.getContentType(), order.getFileData());
    }

    private ProductionOrderEntity findOrderForUpdate(Long id) {
        return productionOrderRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new IllegalArgumentException("Production order not found."));
    }

    private void validateThreeDPrintingOrder(ProductionOrderEntity order) {
        if (order.getType() != ProductionOrderTypeENUM.THREE_D_PRINTING) {
            throw new IllegalArgumentException("Estimated completion is only available for 3D printing orders.");
        }
    }

    private void requireAdmin(Long authenticatedId) {
        if (userService.findActiveUserById(authenticatedId).getRole() != UserRoleENUM.ADMIN) {
            throw new AccessDeniedException("Only administrators can perform this action.");
        }
    }

    private void validateRequest(
            ProductionOrderTypeENUM type,
            Long machineId,
            String notes,
            String dimensions,
            MultipartFile file
    ) {
        if (type == null) {
            throw new IllegalArgumentException("Select a production order type.");
        }
        if (type == ProductionOrderTypeENUM.THREE_D_PRINTING
                && (machineId == null || machineId < 1)) {
            throw new IllegalArgumentException("Select a 3D printer.");
        }
        if (type == ProductionOrderTypeENUM.LASER_CUTTING && machineId != null) {
            throw new IllegalArgumentException("A laser cutting order cannot include a 3D printer.");
        }
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Select a non-empty file to upload.");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException("The uploaded file must not exceed 100 MB.");
        }
        if (file.getOriginalFilename() == null || file.getOriginalFilename().isBlank()) {
            throw new IllegalArgumentException("The uploaded file must have a name.");
        }
        if (sanitizeFileName(file.getOriginalFilename()).length() > 1024) {
            throw new IllegalArgumentException("The uploaded file name must contain at most 1024 characters.");
        }
        if (notes != null && notes.trim().length() > 2000) {
            throw new IllegalArgumentException("Notes must contain at most 2000 characters.");
        }
        if (dimensions == null || dimensions.isBlank()) {
            throw new IllegalArgumentException("Dimensions and specifications are required.");
        }
        if (dimensions.trim().length() > 2000) {
            throw new IllegalArgumentException("Dimensions and specifications must contain at most 2000 characters.");
        }
    }

    private String sanitizeFileName(String fileName) {
        String normalized = fileName.replace('\\', '/');
        String baseName = normalized.substring(normalized.lastIndexOf('/') + 1);
        return baseName.isBlank() ? "upload" : baseName;
    }

    private boolean isThreeDPrinter(String type) {
        return type != null && Normalizer.normalize(type, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .equalsIgnoreCase("Impressao 3D");
    }

    private void validateReview(ReviewProductionOrderDTO review) {
        if (review == null
                || review.status() == null
                || review.status() == ProductionOrderStatusENUM.PENDING) {
            throw new IllegalArgumentException("Select a valid production order status.");
        }
        if (review.adminNotes() != null && review.adminNotes().trim().length() > 500) {
            throw new IllegalArgumentException("Admin notes must contain at most 500 characters.");
        }
        if ((review.status() == ProductionOrderStatusENUM.WAITING_FOR_UPDATE
                || review.status() == ProductionOrderStatusENUM.REJECTED)
                && (review.adminNotes() == null || review.adminNotes().isBlank())) {
            throw new IllegalArgumentException("Admin notes are required for this status.");
        }
    }
}
