package com.cartati.acquirer.merchant.service;

import com.cartati.acquirer.merchant.domain.Merchant;
import com.cartati.acquirer.merchant.domain.MerchantRefund;
import com.cartati.acquirer.merchant.domain.MerchantTransaction;
import com.cartati.acquirer.merchant.domain.MerchantTransactionStatusEvent;
import com.cartati.acquirer.merchant.domain.TerminalStatus;
import com.cartati.acquirer.merchant.dto.DailyAmount;
import com.cartati.acquirer.merchant.dto.DailyStatement;
import com.cartati.acquirer.merchant.dto.MerchantDashboard;
import com.cartati.acquirer.merchant.dto.MerchantPendingRefund;
import com.cartati.acquirer.merchant.dto.MerchantRefundDetail;
import com.cartati.acquirer.merchant.dto.MerchantTransactionDetail;
import com.cartati.acquirer.merchant.dto.StatusCount;
import com.cartati.acquirer.merchant.dto.StatusTimelineEntry;
import com.cartati.acquirer.merchant.dto.StatementLine;
import com.cartati.acquirer.merchant.exception.BusinessException;
import com.cartati.acquirer.merchant.exception.ForbiddenException;
import com.cartati.acquirer.merchant.exception.NotFoundException;
import com.cartati.acquirer.merchant.repository.MerchantRefundRepository;
import com.cartati.acquirer.merchant.repository.MerchantRepository;
import com.cartati.acquirer.merchant.repository.MerchantTransactionRepository;
import com.cartati.acquirer.merchant.repository.MerchantTransactionStatusEventRepository;
import com.cartati.acquirer.merchant.repository.TerminalRepository;
import com.cartati.common.status.TransactionStatus;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * MER-03 transaction detail, MER-05 daily statement and MER-06 dashboard.
 * Like MER-02, every method checks that the path merchant belongs to X-User-Id.
 * All day boundaries use the contract's local zone (Africa/Casablanca).
 */
@Service
public class MerchantReportingService {

    private static final ZoneId LOCAL_ZONE = ZoneId.of("Africa/Casablanca");
    private static final String STATUS_REFUNDED = "REMBOURSEE";
    private static final String STATUS_REFUSED = "REFUSEE";
    private static final String STATUS_PENDING = "PENDING";
    private static final List<String> DECIDED_REFUND_STATUSES = List.of(STATUS_REFUNDED, STATUS_REFUSED);
    private static final Set<TransactionStatus> COLLECTED = EnumSet.of(
            TransactionStatus.CAPTUREE, TransactionStatus.REMBOURSEE);
    private static final Set<TransactionStatus> ACCEPTED = EnumSet.of(
            TransactionStatus.AUTORISEE, TransactionStatus.CAPTUREE, TransactionStatus.REMBOURSEE);
    private static final Set<TransactionStatus> REFUSED = EnumSet.of(
            TransactionStatus.REFUSEE, TransactionStatus.ANNULEE);

    private final MerchantRepository merchants;
    private final MerchantTransactionRepository transactions;
    private final MerchantTransactionStatusEventRepository statusEvents;
    private final MerchantRefundRepository refunds;
    private final TerminalRepository terminals;

    public MerchantReportingService(MerchantRepository merchants,
                                    MerchantTransactionRepository transactions,
                                    MerchantTransactionStatusEventRepository statusEvents,
                                    MerchantRefundRepository refunds,
                                    TerminalRepository terminals) {
        this.merchants = merchants;
        this.transactions = transactions;
        this.statusEvents = statusEvents;
        this.refunds = refunds;
        this.terminals = terminals;
    }

    @Transactional(readOnly = true)
    public MerchantTransactionDetail transactionDetail(UUID userId, UUID merchantId, UUID transactionId) {
        requireOwnedMerchant(userId, merchantId);

        MerchantTransaction tx = transactions.findByTransactionIdAndMerchantId(transactionId, merchantId.toString())
                .orElseThrow(() -> new NotFoundException("Transaction not found: " + transactionId));

        long refundedMinor = refunds.sumAmountByTransactionIdAndStatusIn(
                transactionId, List.of(STATUS_REFUNDED));
        List<MerchantRefund> decidedRefunds = refunds.findByTransactionIdAndStatusInOrderByCreatedAtAsc(
                transactionId, DECIDED_REFUND_STATUSES);

        List<StatusTimelineEntry> timeline = statusEvents.findByTransactionIdOrderBySequenceAsc(transactionId)
                .stream()
                .map(MerchantReportingService::toTimelineEntry)
                .collect(Collectors.toCollection(ArrayList::new));
        if (timeline.isEmpty()) {
            // Transactions projected before the status-history table existed still have a timeline.
            timeline.add(new StatusTimelineEntry(tx.getStatus(), tx.getUpdatedAt(), detail(tx)));
        }

        List<MerchantRefundDetail> refundDetails = new ArrayList<>();
        long runningRefunded = 0L;
        for (MerchantRefund refund : decidedRefunds) {
            TransactionStatus status = TransactionStatus.valueOf(refund.getStatus());
            if (refund.getStatus().equals(STATUS_REFUNDED)) {
                runningRefunded += refund.getAmountMinor();
            }
            refundDetails.add(new MerchantRefundDetail(
                    refund.getRefundId(),
                    refundReference(refund.getRefundId()),
                    refund.getCreatedAt(),
                    runningRefunded >= tx.getCapturedAmountMinor() ? "TOTAL" : "PARTIEL",
                    status,
                    refund.getAmountMinor()));
            if (refund.getStatus().equals(STATUS_REFUNDED)) {
                Instant at = refund.getRespondedAt() != null ? refund.getRespondedAt() : refund.getCreatedAt();
                // A partial refund keeps the payment CAPTUREE (statuts-et-codes-de-refus.md, rule 5).
                boolean total = runningRefunded >= tx.getCapturedAmountMinor();
                timeline.add(new StatusTimelineEntry(
                        total ? TransactionStatus.REMBOURSEE : TransactionStatus.CAPTUREE, at,
                        (total ? "Remboursement total " : "Remboursement partiel ")
                                + refundReference(refund.getRefundId())));
            }
        }
        timeline.sort(Comparator.comparing(StatusTimelineEntry::at));

        MerchantPendingRefund pendingRefund = refunds.findByTransactionIdAndStatusInOrderByCreatedAtAsc(
                        transactionId, List.of(STATUS_PENDING)).stream()
                .findFirst()
                .map(refund -> new MerchantPendingRefund(refund.getRefundId(), refund.getAmountMinor()))
                .orElse(null);

        var row = MerchantTransactionService.toResponse(tx);
        return new MerchantTransactionDetail(
                row.transactionId(), row.reference(), row.createdAt(), row.maskedPan(),
                row.terminalId(), row.terminalLabel(), row.channel(), row.status(), row.refusalCode(),
                row.amountMinor(), row.currency(), row.cardholderName(),
                tx.getAuthorizationCode(), tx.getCapturedAmountMinor(), refundedMinor,
                List.copyOf(timeline), List.copyOf(refundDetails), pendingRefund);
    }

    @Transactional(readOnly = true)
    public DailyStatement dailyStatement(UUID userId, UUID merchantId, String date) {
        requireOwnedMerchant(userId, merchantId);
        LocalDate day = parseDate(date);
        DayRange range = dayRange(day);
        String merchant = merchantId.toString();

        List<MerchantTransaction> dayTransactions = transactions
                .findByMerchantIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(
                        merchant, range.from(), range.to());
        Map<UUID, MerchantTransaction> transactionById = dayTransactions.stream()
                .collect(Collectors.toMap(MerchantTransaction::getTransactionId, Function.identity()));
        List<MerchantRefund> dayRefunds = refunds
                .findByMerchantIdAndStatusAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(
                        merchant, STATUS_REFUNDED, range.from(), range.to());

        List<StatementLine> lines = new ArrayList<>();
        long capturedMinor = 0L;
        int capturedCount = 0;
        for (MerchantTransaction tx : dayTransactions) {
            long signed = COLLECTED.contains(tx.getStatus()) ? tx.getCapturedAmountMinor() : 0L;
            if (signed > 0) {
                capturedMinor += signed;
                capturedCount++;
            }
            lines.add(new StatementLine(
                    tx.getCreatedAt(), tx.getCreatedAt(), tx.getReference(), "PAYMENT",
                    tx.getMaskedPan(), tx.getStatus(), signed, tx.getAmountMinor()));
        }

        long refundedMinor = 0L;
        for (MerchantRefund refund : dayRefunds) {
            refundedMinor += refund.getAmountMinor();
            MerchantTransaction tx = transactionById.get(refund.getTransactionId());
            lines.add(new StatementLine(
                    refund.getCreatedAt(), refund.getCreatedAt(), refundReference(refund.getRefundId()),
                    "REFUND", tx != null ? tx.getMaskedPan() : null, TransactionStatus.REMBOURSEE,
                    -refund.getAmountMinor(), refund.getAmountMinor()));
        }
        lines.sort(Comparator.comparing(StatementLine::at));

        return new DailyStatement(day.toString(), capturedMinor, capturedCount,
                refundedMinor, dayRefunds.size(), capturedMinor - refundedMinor, List.copyOf(lines));
    }

    @Transactional(readOnly = true)
    public MerchantDashboard dashboard(UUID userId, UUID merchantId) {
        requireOwnedMerchant(userId, merchantId);
        String merchant = merchantId.toString();
        LocalDate today = LocalDate.now(LOCAL_ZONE);

        List<MerchantTransaction> todays = transactions
                .findByMerchantIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(
                        merchant, dayRange(today).from(), dayRange(today).to());
        long revenueToday = capturedAmount(merchant, today);
        long revenueWeekAgo = capturedAmount(merchant, today.minusDays(7));
        int trend = revenueWeekAgo > 0
                ? (int) Math.round(100.0 * (revenueToday - revenueWeekAgo) / revenueWeekAgo)
                : 0;

        long pending = todays.stream().filter(tx -> tx.getStatus().isPending()).count();
        long accepted = todays.stream().filter(tx -> ACCEPTED.contains(tx.getStatus())).count();
        long refused = todays.stream().filter(tx -> REFUSED.contains(tx.getStatus())).count();
        double acceptance = accepted + refused == 0
                ? 100.0
                : Math.round(1000.0 * accepted / (accepted + refused)) / 10.0;

        List<MerchantRefund> refundsToday = refunds
                .findByMerchantIdAndStatusAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(
                        merchant, STATUS_REFUNDED, dayRange(today).from(), dayRange(today).to());
        long refundsTodayMinor = refundsToday.stream().mapToLong(MerchantRefund::getAmountMinor).sum();

        List<DailyAmount> last7Days = new ArrayList<>();
        for (int i = 6; i >= 0; i--) {
            LocalDate day = today.minusDays(i);
            last7Days.add(new DailyAmount(dayLabel(day), day.toString(), capturedAmount(merchant, day)));
        }
        List<StatusCount> statusMix = Arrays.stream(TransactionStatus.values())
                .map(status -> new StatusCount(status,
                        todays.stream().filter(tx -> tx.getStatus() == status).count()))
                .toList();

        return new MerchantDashboard(
                revenueToday, trend, todays.size(), (int) pending, acceptance,
                refundsTodayMinor, refundsToday.size(),
                (int) terminals.countByMerchantIdAndStatus(merchantId, TerminalStatus.ACTIVE),
                last7Days, statusMix,
                transactions.findTop10ByMerchantIdOrderByCreatedAtDesc(merchant).stream()
                        .map(MerchantTransactionService::toResponse)
                        .toList());
    }

    private void requireOwnedMerchant(UUID userId, UUID merchantId) {
        if (userId == null) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "X-User-Id is required");
        }
        Merchant caller = merchants.findByOwnerUserId(userId)
                .orElseThrow(() -> new ForbiddenException("No merchant linked to user " + userId));
        if (!caller.getId().equals(merchantId)) {
            throw new ForbiddenException("Merchant " + merchantId + " does not belong to user " + userId);
        }
    }

    private long capturedAmount(String merchantId, LocalDate day) {
        DayRange range = dayRange(day);
        return statusEvents.sumCapturedAmountByMerchantAndStatusAndOccurredAtBetween(
                merchantId, TransactionStatus.CAPTUREE, range.from(), range.to());
    }

    private static LocalDate parseDate(String date) {
        if (date == null || date.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "date is required (YYYY-MM-DD)");
        }
        try {
            return LocalDate.parse(date.trim());
        } catch (DateTimeParseException ex) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "date must be YYYY-MM-DD");
        }
    }

    private static DayRange dayRange(LocalDate day) {
        return new DayRange(
                day.atStartOfDay(LOCAL_ZONE).toInstant(),
                day.plusDays(1).atStartOfDay(LOCAL_ZONE).toInstant());
    }

    private static String dayLabel(LocalDate day) {
        return switch (day.getDayOfWeek()) {
            case MONDAY -> "Lun";
            case TUESDAY -> "Mar";
            case WEDNESDAY -> "Mer";
            case THURSDAY -> "Jeu";
            case FRIDAY -> "Ven";
            case SATURDAY -> "Sam";
            case SUNDAY -> "Dim";
        };
    }

    private static StatusTimelineEntry toTimelineEntry(MerchantTransactionStatusEvent event) {
        String detail = null;
        if (event.getRefusalCode() != null) {
            detail = "Refus: " + event.getRefusalCode().name();
        } else if (event.getAuthorizationCode() != null) {
            detail = "Auth: " + event.getAuthorizationCode();
        }
        return new StatusTimelineEntry(event.getStatus(), event.getOccurredAt(), detail);
    }

    private static String detail(MerchantTransaction tx) {
        if (tx.getRefusalCode() != null) {
            return "Refus: " + tx.getRefusalCode().name();
        }
        if (tx.getAuthorizationCode() != null) {
            return "Auth: " + tx.getAuthorizationCode();
        }
        return null;
    }

    private static String refundReference(UUID refundId) {
        return "RF-" + refundId.toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
    }

    private record DayRange(Instant from, Instant to) {}
}
