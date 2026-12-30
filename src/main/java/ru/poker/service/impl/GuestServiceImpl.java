package ru.poker.service.impl;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.poker.config.LedgerProperties;
import ru.poker.dto.GuestDto;
import ru.poker.entity.AccountEntity;
import ru.poker.entity.CommandLogEntity;
import ru.poker.entity.GuestEntity;
import ru.poker.entity.TransferEntity;
import ru.poker.enums.AccountKind;
import ru.poker.enums.CommandState;
import ru.poker.enums.TransferReason;
import ru.poker.exception.CommandNotReservedException;
import ru.poker.exception.InvalidNicknameException;
import ru.poker.exception.LedgerConflictException;
import ru.poker.repository.AccountRepository;
import ru.poker.repository.CommandLogRepository;
import ru.poker.repository.GuestRepository;
import ru.poker.repository.TransferRepository;
import ru.poker.service.GuestService;
import ru.poker.util.HashingUtil;

import java.time.Instant;
import java.util.UUID;

/**
 * Сервис регистрации гостя и выпуска стартовых фишек.
 *
 * Все правила находятся здесь. Репозитории выполняют только SQL, сущности
 * отображают таблицы, а транзакционная граница объявлена {@link Transactional}.
 */
@Service
public class GuestServiceImpl implements GuestService {
    private final GuestRepository guestRepository;
    private final AccountRepository accountRepository;
    private final CommandLogRepository commandLogRepository;
    private final TransferRepository transferRepository;
    private final LedgerProperties ledgerProperties;

    public GuestServiceImpl(final GuestRepository guestRepository,
                            final AccountRepository accountRepository,
                            final CommandLogRepository commandLogRepository,
                            final TransferRepository transferRepository,
                            final LedgerProperties ledgerProperties) {
        this.guestRepository = guestRepository;
        this.accountRepository = accountRepository;
        this.commandLogRepository = commandLogRepository;
        this.transferRepository = transferRepository;
        this.ledgerProperties = ledgerProperties;
    }

    @Override
    @Transactional
    public GuestDto registerGuest(final String rawNickname) {
        final String nickname = normalizeNickname(rawNickname);
        final Instant now = Instant.now();
        final UUID guestId = UUID.randomUUID();
        final GuestEntity guest = new GuestEntity(guestId, nickname, now);
        guestRepository.insertGuest(guest.getId(), guest.getNickname(), guest.getCreatedAt());

        final UUID walletId = createWallet(guestId);
        final UUID commandId = reserveIssueCommand(guestId, walletId, now);
        final long balance = issueStartingChipsInTransaction(commandId, walletId);
        return new GuestDto(guestId, nickname, now, walletId, balance);
    }

    @Override
    @Transactional
    public long issueStartingChips(final UUID commandId, final UUID walletId) {
        if (commandId == null || walletId == null) {
            throw new IllegalArgumentException("Команда и кошелёк обязательны");
        }
        return issueStartingChipsInTransaction(commandId, walletId);
    }

    private String normalizeNickname(final String rawNickname) {
        final String nickname = rawNickname == null ? "" : rawNickname.strip();
        if (nickname.isEmpty()) {
            throw new InvalidNicknameException("Ник не может быть пустым");
        }
        return nickname;
    }

    private UUID createWallet(final UUID guestId) {
        final UUID walletId = UUID.randomUUID();
        final AccountEntity wallet = new AccountEntity(walletId, AccountKind.WALLET,
                guestId, null, null, 0L);
        accountRepository.insertAccount(wallet.getId(), wallet.getKind(), wallet.getGuestId(),
                wallet.getSeatId(), wallet.getHandId());
        return walletId;
    }

    private UUID reserveIssueCommand(final UUID guestId, final UUID walletId, final Instant now) {
        final UUID commandId = UUID.randomUUID();
        final byte[] hash = HashingUtil.sha256(TransferReason.GUEST_ISSUE.code() + "|" + guestId
                + "|" + walletId + "|" + ledgerProperties.guestInitialChips());
        final CommandLogEntity command = new CommandLogEntity(commandId, ledgerProperties.systemIssueActor(),
                guestId.toString(), hash, null, null, CommandState.RESERVED.outcomeJson(), now);
        commandLogRepository.insertCommand(command.getId(), command.getActorKey(), command.getRequestKey(),
                command.getPayloadHash(), command.getTableId(), command.getAppliedVersion(),
                command.getOutcome(), command.getCreatedAt());
        return commandId;
    }

    private long issueStartingChipsInTransaction(final UUID commandId, final UUID walletId) {
        lockCommandAndRequireReserved(commandId);
        final UUID issueAccountId = findIssueAccountId();
        // Блокируем счета в едином порядке UUID, чтобы два конкурентных
        // выпуска не могли взаимно заблокировать друг друга.
        final UUID firstId = issueAccountId.compareTo(walletId) <= 0 ? issueAccountId : walletId;
        final UUID secondId = firstId.equals(issueAccountId) ? walletId : issueAccountId;
        final AccountEntity firstLocked = lockAccount(firstId);
        final AccountEntity secondLocked = lockAccount(secondId);
        final AccountEntity issueAccount = firstId.equals(issueAccountId) ? firstLocked : secondLocked;
        final AccountEntity walletAccount = firstId.equals(issueAccountId) ? secondLocked : firstLocked;
        validateIssueAccounts(issueAccount, walletAccount, walletId);
        checkNoPreviousIssue(walletId);

        final long newIssueBalance = subtractChips(issueAccount.getBalance());
        final long newWalletBalance = addChips(walletAccount.getBalance());
        insertTransferRecord(commandId, issueAccount, walletAccount);
        accountRepository.updateBalance(issueAccount.getId(), newIssueBalance, issueAccount.getBalance());
        accountRepository.updateBalance(walletAccount.getId(), newWalletBalance, walletAccount.getBalance());
        completeCommand(commandId);
        return newWalletBalance;
    }

    private void lockCommandAndRequireReserved(final UUID commandId) {
        final CommandState state = commandLogRepository.lockAndGetState(commandId)
                .orElseThrow(() -> new CommandNotReservedException("Команда выпуска не найдена"));
        if (state != CommandState.RESERVED) {
            throw new CommandNotReservedException("Команда уже завершена или не зарезервирована");
        }
    }

    private UUID findIssueAccountId() {
        return accountRepository.findByKind(AccountKind.ISSUE)
                .map(AccountEntity::getId)
                .orElseThrow(() -> new LedgerConflictException("Системный счёт ISSUE отсутствует"));
    }

    private AccountEntity lockAccount(final UUID accountId) {
        return accountRepository.lockById(accountId)
                .orElseThrow(() -> new LedgerConflictException("Счёт не найден: " + accountId));
    }

    private void validateIssueAccounts(final AccountEntity issue, final AccountEntity wallet,
                                       final UUID walletId) {
        if (issue.getKind() != AccountKind.ISSUE) {
            throw new LedgerConflictException("Ожидался системный счёт ISSUE");
        }
        if (!wallet.getId().equals(walletId) || wallet.getKind() != AccountKind.WALLET) {
            throw new LedgerConflictException("Ожидался кошелёк гостя");
        }
        if (wallet.getBalance() != 0L) {
            throw new LedgerConflictException("Стартовый выпуск возможен только на нулевой кошелёк");
        }
        if (issue.getBalance() > 0L) {
            throw new LedgerConflictException("Счёт ISSUE не может иметь положительный баланс");
        }
    }

    private void checkNoPreviousIssue(final UUID walletId) {
        final long issued = transferRepository.countByDestinationAndReason(
                walletId, TransferReason.GUEST_ISSUE);
        if (issued != 0L) {
            throw new LedgerConflictException("Кошелёк уже получил стартовый выпуск");
        }
    }

    private void insertTransferRecord(final UUID commandId, final AccountEntity issue,
                                      final AccountEntity wallet) {
        final TransferEntity transfer = new TransferEntity(UUID.randomUUID(), commandId, 1,
                issue.getId(), wallet.getId(), ledgerProperties.guestInitialChips(),
                TransferReason.GUEST_ISSUE, Instant.now());
        transferRepository.insertTransfer(transfer.getId(), transfer.getCommandId(), transfer.getLineNo(),
                transfer.getFromAccountId(), transfer.getToAccountId(), transfer.getAmount(),
                transfer.getReason(), transfer.getCreatedAt());
    }

    private void completeCommand(final UUID commandId) {
        final int finished = commandLogRepository.completeReservedCommand(
                commandId, CommandState.COMPLETED.outcomeJson());
        if (finished != 1) {
            throw new LedgerConflictException("Не удалось завершить команду выпуска");
        }
    }

    private long subtractChips(final long balance) {
        try {
            return Math.subtractExact(balance, ledgerProperties.guestInitialChips());
        } catch (ArithmeticException overflow) {
            throw new LedgerConflictException("Переполнение баланса ISSUE");
        }
    }

    private long addChips(final long balance) {
        try {
            return Math.addExact(balance, ledgerProperties.guestInitialChips());
        } catch (ArithmeticException overflow) {
            throw new LedgerConflictException("Переполнение баланса кошелька");
        }
    }
}
