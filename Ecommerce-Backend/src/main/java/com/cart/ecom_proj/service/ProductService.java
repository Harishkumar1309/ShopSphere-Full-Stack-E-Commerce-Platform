package com.cart.ecom_proj.service;

import com.cart.ecom_proj.dto.ApiDtos.PageResponse;
import com.cart.ecom_proj.dto.ApiDtos.ProductRequest;
import com.cart.ecom_proj.dto.ApiDtos.ProductResponse;
import com.cart.ecom_proj.model.Category;
import com.cart.ecom_proj.model.OrderStatus;
import com.cart.ecom_proj.model.Product;
import com.cart.ecom_proj.model.ProductImage;
import com.cart.ecom_proj.repo.CategoryRepo;
import com.cart.ecom_proj.repo.OrderLineRepo;
import com.cart.ecom_proj.repo.ProductImageRepo;
import com.cart.ecom_proj.repo.ProductRepo;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class ProductService {
    private static final long MAX_IMAGE_SIZE = 5 * 1024 * 1024;
    private static final List<OrderStatus> NON_ACTIVE_ORDER_STATUSES =
            List.of(OrderStatus.CANCELLED, OrderStatus.DELIVERED);

    private final ProductRepo productRepo;
    private final ProductImageRepo productImageRepo;
    private final OrderLineRepo orderLineRepo;
    private final CategoryRepo categoryRepo;

    public ProductService(
            ProductRepo productRepo,
            ProductImageRepo productImageRepo,
            OrderLineRepo orderLineRepo,
            CategoryRepo categoryRepo
    ) {
        this.productRepo = productRepo;
        this.productImageRepo = productImageRepo;
        this.orderLineRepo = orderLineRepo;
        this.categoryRepo = categoryRepo;
    }

    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> getProducts(String category, Pageable pageable) {
        Page<Product> result;
        if (category != null && !category.isBlank()) {
            result = productRepo.findByCategoryIgnoreCase(category.trim(), pageable);
        } else {
            result = productRepo.findAll(pageable);
        }
        return PageResponse.from(result.map(ProductService::toResponse));
    }

    @Transactional(readOnly = true)
    public Product getProductById(int id) {
        return productRepo.findById(id).orElse(null);
    }

    @Transactional(readOnly = true)
    public ProductResponse getProductResponseById(int id) {
        Product product = productRepo.findById(id).orElse(null);
        return product == null ? null : toResponse(product);
    }

    @Transactional(readOnly = true)
    public ProductImage getProductImage(int productId) {
        return productImageRepo.findById(productId).orElse(null);
    }

    @Transactional
    public ProductResponse addProduct(ProductRequest request, MultipartFile imageFile) throws IOException {
        validateProductRequest(request, true);
        Category category = requireCategory(request.category().trim());
        ValidatedImage validatedImage = validateImage(imageFile);

        Product product = new Product();
        product.setId(0);
        applyMetadata(product, request, category);
        int stockQuantity = request.stockQuantity();
        product.setStockQuantity(stockQuantity);
        boolean active = Boolean.TRUE.equals(request.productAvailable());
        product.setActive(active);
        product.setProductAvailable(active && stockQuantity > 0);
        product.setImageName(validatedImage.fileName());
        product.setImageType(validatedImage.mediaType());

        Product saved = productRepo.saveAndFlush(product);
        ProductImage image = new ProductImage(
                saved,
                validatedImage.bytes(),
                validatedImage.mediaType(),
                validatedImage.fileName(),
                validatedImage.etag()
        );
        productImageRepo.save(image);
        return toResponse(saved);
    }

    @Transactional
    public ProductResponse updateProduct(int id, ProductRequest request, MultipartFile imageFile) throws IOException {
        validateProductRequest(request, false);
        Category category = requireCategory(request.category().trim());
        Product existing = productRepo.findByIdForUpdate(id).orElse(null);
        if (existing == null) {
            return null;
        }

        // Metadata updates must never overwrite stockQuantity or productAvailable
        // modified concurrently by checkout or /api/admin/inventory/{productId}.
        applyMetadata(existing, request, category);

        if (imageFile != null && !imageFile.isEmpty()) {
            ValidatedImage validatedImage = validateImage(imageFile);
            existing.setImageName(validatedImage.fileName());
            existing.setImageType(validatedImage.mediaType());
            ProductImage productImage = productImageRepo.findById(id)
                    .map(current -> {
                        current.setImageData(validatedImage.bytes());
                        current.setImageType(validatedImage.mediaType());
                        current.setImageName(validatedImage.fileName());
                        current.setEtag(validatedImage.etag());
                        return current;
                    })
                    .orElseGet(() -> new ProductImage(
                            existing,
                            validatedImage.bytes(),
                            validatedImage.mediaType(),
                            validatedImage.fileName(),
                            validatedImage.etag()
                    ));
            productImageRepo.save(productImage);
        }
        return toResponse(productRepo.save(existing));
    }

    @Transactional
    public void deleteProduct(int id) {
        Product existing = productRepo.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found."));
        if (orderLineRepo.existsByProductIdAndOrder_StatusNotIn(existing.getId(), NON_ACTIVE_ORDER_STATUSES)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "This product is part of an active order and cannot be deleted."
            );
        }
        // Preserve terminal historical order snapshots while maintaining FK integrity.
        orderLineRepo.detachProductReference(existing.getId());
        productImageRepo.deleteById(existing.getId());
        productRepo.delete(existing);
    }

    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> searchProducts(String keyword, Pageable pageable) {
        if (keyword == null || keyword.isBlank()) {
            return PageResponse.empty(pageable.getPageNumber(), pageable.getPageSize());
        }
        String trimmed = keyword.trim();
        if (trimmed.length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Search keyword must not exceed 100 characters.");
        }
        Page<Product> result = productRepo.searchProducts(escapeLikePattern(trimmed), pageable);
        return PageResponse.from(result.map(ProductService::toResponse));
    }

    static String escapeLikePattern(String value) {
        return value
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    public static ProductResponse toResponse(Product product) {
        return new ProductResponse(
                product.getId(),
                product.getName(),
                product.getModel(),
                product.getDescription(),
                product.getBrand(),
                product.getPrice(),
                product.getCategory(),
                product.getSpecifications(),
                product.getReleaseDate(),
                product.isProductAvailable(),
                product.getStockQuantity(),
                product.getImageName(),
                product.getImageType()
        );
    }

    private static void applyMetadata(Product target, ProductRequest request, Category category) {
        target.setName(request.name().trim());
        target.setModel(request.model().trim());
        target.setBrand(request.brand().trim());
        target.setDescription(request.description().trim());
        target.setCategoryEntity(category);
        target.setCategory(category.getName());
        target.setPrice(request.price());
        target.setReleaseDate(request.releaseDate());
        target.setSpecifications(request.specifications());
    }

    private static void validateProductRequest(ProductRequest request, boolean requireStock) {
        if (request == null
                || isBlank(request.name())
                || isBlank(request.model())
                || isBlank(request.brand())
                || isBlank(request.description())
                || isBlank(request.category())
                || request.price() == null
                || request.price().compareTo(BigDecimal.ZERO) <= 0
                || request.releaseDate() == null
                || request.specifications() == null
                || request.specifications().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Product details are incomplete or invalid.");
        }
        if (requireStock && (request.stockQuantity() == null || request.stockQuantity() < 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Stock quantity must be 0 or greater.");
        }
        validateSpecifications(request.specifications());
    }

    private static void validateSpecifications(Map<String, Object> specifications) {
        Object size = specifications.get("size");
        Object color = specifications.get("color");
        Object features = specifications.get("features");
        if (!(size instanceof String sizeText) || sizeText.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Specifications must include a size.");
        }
        if (!(color instanceof String colorText) || colorText.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Specifications must include a color.");
        }
        if (!(features instanceof Collection<?> featureList) || featureList.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Specifications must include at least one feature.");
        }
        for (Object feature : featureList) {
            if (!(feature instanceof String featureText) || featureText.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Specifications features must be non-empty text.");
            }
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private Category requireCategory(String categoryName) {
        return categoryRepo.findByNameIgnoreCase(categoryName)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose an existing product category."));
    }

    private static ValidatedImage validateImage(MultipartFile imageFile) throws IOException {
        if (imageFile == null || imageFile.isEmpty() || imageFile.getSize() > MAX_IMAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose an image smaller than 5 MB.");
        }

        byte[] image = imageFile.getBytes();
        String detectedType = detectImageType(image);
        String declaredType = imageFile.getContentType();
        if (detectedType == null || !isCompatibleImageMimeType(detectedType, declaredType)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Only valid JPEG, PNG, GIF, or WEBP images are supported."
            );
        }

        return new ValidatedImage(
                image,
                detectedType,
                sanitizeImageName(imageFile.getOriginalFilename()),
                sha256Hex(image)
        );
    }

    private static String sha256Hex(byte[] data) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable.", exception);
        }
    }

    private static boolean isCompatibleImageMimeType(String detectedType, String declaredType) {
        if (declaredType == null || declaredType.isBlank()) {
            return false;
        }
        String normalized = declaredType.trim().toLowerCase(Locale.ROOT);
        if (detectedType.equalsIgnoreCase(normalized)) {
            return true;
        }
        // Some browsers/tools send non-standard image/jpg for genuine JPEG files.
        return "image/jpeg".equals(detectedType) && "image/jpg".equals(normalized);
    }

    private static String sanitizeImageName(String originalName) {
        if (originalName == null || originalName.isBlank()) {
            return "product-image";
        }
        String baseName = Paths.get(originalName).getFileName().toString()
                .replaceAll("[\\p{Cntrl}\\\\/]+", "")
                .trim();
        if (baseName.isEmpty()) {
            return "product-image";
        }
        return baseName.length() > 255 ? baseName.substring(baseName.length() - 255) : baseName;
    }

    private static String detectImageType(byte[] image) {
        if (image.length >= 8
                && (image[0] & 0xff) == 0x89
                && image[1] == 0x50
                && image[2] == 0x4e
                && image[3] == 0x47
                && image[4] == 0x0d
                && image[5] == 0x0a
                && image[6] == 0x1a
                && image[7] == 0x0a) {
            return "image/png";
        }
        if (image.length >= 3
                && (image[0] & 0xff) == 0xff
                && (image[1] & 0xff) == 0xd8
                && (image[2] & 0xff) == 0xff) {
            return "image/jpeg";
        }
        if (image.length >= 6
                && image[0] == 'G'
                && image[1] == 'I'
                && image[2] == 'F'
                && image[3] == '8'
                && (image[4] == '7' || image[4] == '9')
                && image[5] == 'a') {
            return "image/gif";
        }
        if (image.length >= 12
                && image[0] == 'R'
                && image[1] == 'I'
                && image[2] == 'F'
                && image[3] == 'F'
                && image[8] == 'W'
                && image[9] == 'E'
                && image[10] == 'B'
                && image[11] == 'P') {
            return "image/webp";
        }
        return null;
    }

    private record ValidatedImage(byte[] bytes, String mediaType, String fileName, String etag) {
    }
}
