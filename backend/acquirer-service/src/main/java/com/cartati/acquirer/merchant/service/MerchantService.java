package com.cartati.acquirer.merchant.service;

import com.cartati.acquirer.merchant.domain.Merchant;
import com.cartati.acquirer.merchant.domain.MerchantStatus;
import com.cartati.acquirer.merchant.dto.MerchantCreateRequest;
import com.cartati.acquirer.merchant.dto.MerchantNameResponse;
import com.cartati.acquirer.merchant.dto.MerchantResponse;
import com.cartati.acquirer.merchant.dto.MerchantUpdateRequest;
import com.cartati.acquirer.merchant.exception.BusinessException;
import com.cartati.acquirer.merchant.exception.ConflictException;
import com.cartati.acquirer.merchant.exception.NotFoundException;
import com.cartati.acquirer.merchant.mapper.MerchantMapper;
import com.cartati.acquirer.merchant.repository.MerchantRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class MerchantService {

    private final MerchantRepository merchantRepository;
    private final MerchantMapper merchantMapper;

    public MerchantService(MerchantRepository merchantRepository, MerchantMapper merchantMapper) {
        this.merchantRepository = merchantRepository;
        this.merchantMapper = merchantMapper;
    }

    @Transactional
    public MerchantResponse create(MerchantCreateRequest request) {
        if (merchantRepository.existsByLegalId(request.legalId())) {
            throw new ConflictException("MERCHANT_LEGAL_ID_CONFLICT", "A merchant with this legalId already exists");
        }
        Merchant merchant = new Merchant();
        merchant.setName(request.name());
        merchant.setLegalId(request.legalId());
        merchant.setStatus(request.status() != null ? request.status() : MerchantStatus.ACTIVE);
        merchant.setOwnerUserId(request.ownerUserId());
        return merchantMapper.toResponse(merchantRepository.save(merchant));
    }

    @Transactional(readOnly = true)
    public List<MerchantResponse> list() {
        return merchantRepository.findAll().stream().map(merchantMapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public MerchantResponse get(UUID merchantId) {
        return merchantMapper.toResponse(findMerchant(merchantId));
    }

    /** The name only, for the cardholder's history. 404 if unknown. */
    @Transactional(readOnly = true)
    public MerchantNameResponse name(UUID merchantId) {
        Merchant merchant = findMerchant(merchantId);
        return new MerchantNameResponse(merchant.getId(), merchant.getName());
    }

    /** MER-01: merchant linked to the connected user, set by the gateway in X-User-Id. */
    @Transactional(readOnly = true)
    public MerchantResponse me(UUID userId) {
        if (userId == null) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "X-User-Id is required");
        }
        return merchantRepository.findByOwnerUserId(userId)
                .map(merchantMapper::toResponse)
                .orElseThrow(() -> new NotFoundException("No merchant linked to user " + userId));
    }

    @Transactional(readOnly = true)
    public Optional<UUID> findMerchantIdByOwnerUserId(UUID userId) {
        if (userId == null) {
            return Optional.empty();
        }
        return merchantRepository.findByOwnerUserId(userId).map(Merchant::getId);
    }

    @Transactional
    public MerchantResponse update(UUID merchantId, MerchantUpdateRequest request) {
        Merchant merchant = findMerchant(merchantId);
        if (merchantRepository.existsByLegalIdAndIdNot(request.legalId(), merchantId)) {
            throw new ConflictException("MERCHANT_LEGAL_ID_CONFLICT", "A merchant with this legalId already exists");
        }
        merchant.setName(request.name());
        merchant.setLegalId(request.legalId());
        merchant.setStatus(request.status());
        merchant.setOwnerUserId(request.ownerUserId());
        return merchantMapper.toResponse(merchantRepository.save(merchant));
    }

    @Transactional
    public void delete(UUID merchantId) {
        Merchant merchant = findMerchant(merchantId);
        merchantRepository.delete(merchant);
    }

    @Transactional(readOnly = true)
    public Merchant findMerchant(UUID merchantId) {
        return merchantRepository.findById(merchantId)
                .orElseThrow(() -> new NotFoundException("Merchant not found: " + merchantId));
    }
}
