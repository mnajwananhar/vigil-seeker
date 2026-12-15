package com.vigilseeker.app.data

import androidx.compose.runtime.Immutable
import com.vigilseeker.app.util.SolanaMath
import kotlin.math.abs

enum class SendFirewallStatus {
    SAFE_CONTACT,
    SAFE_KNOWN_WALLET,
    CAUTION_UNFUNDED_WALLET,
    CAUTION_UNVERIFIED_OFFLINE,
    DANGER_ADDRESS_POISONING,
    BLOCKED_SELF_SEND,
    BLOCKED_TOKEN_MINT,
    BLOCKED_PROGRAM,
    BLOCKED_TOKEN_ACCOUNT,
    BLOCKED_PDA,
}

data class OnChainRecipientAccountProbe(
    val address: String,
    val exists: Boolean,
    val lamports: Long,
    val ownerProgram: String?,
    val executable: Boolean,
    val parsedType: String?,
    val tokenAccountOwner: String?,
    val hasPastTransactions: Boolean,
    val probeSucceeded: Boolean,
)

data class TrustedAddressRef(
    val address: String,
    val label: String,
    val isContact: Boolean,
    val isPriorRecipient: Boolean = false,
)

@Immutable
data class SendFirewallReport(
    val targetAddress: String,
    val status: SendFirewallStatus,
    val title: String,
    val detail: String,
    val matchedContactName: String? = null,
    val poisonedLookalikeLabel: String? = null,
    val poisonedLookalikeAddress: String? = null,
    val poisonMatchPrefixLen: Int = 0,
    val poisonMatchSuffixLen: Int = 0,
    val suggestedOwnerWallet: String? = null,
    val isHardBlocked: Boolean = false,
    val requiresExplicitAck: Boolean = false,
    val minRentSolRequired: Double? = null,
)

/**
 * Pure, deterministic Send Firewall combining:
 *  1. Self-send protection
 *  2. On-chain account type verification (blocks Token Mints, executable Programs, PDAs, and catches ATAs with 1-tap owner-wallet recovery)
 *  3. Anti-Address-Poisoning vanity lookalike detector (compares against Address Book, watched wallets, and non-dust historical counterparties)
 *  4. Unfunded brand-new wallet detector + Solana rent-exemption minimum guard (~0.000891 SOL)
 *  5. Honest offline fallback (never fakes a green "Safe" badge when RPC probe fails)
 */
object SendFirewallEvaluator {
    const val SYSTEM_PROGRAM_ID = "11111111111111111111111111111111"
    const val SPL_TOKEN_PROGRAM_ID = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"
    const val TOKEN_2022_PROGRAM_ID = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb"
    const val MIN_NEW_ACCOUNT_RENT_SOL = 0.000891

    fun buildTrustedReferences(
        ownWallet: String?,
        contacts: List<AddressBookContact>,
        watchedWallets: List<WatchedWallet>,
        ownHistory: List<WalletHistoryItem>,
    ): List<TrustedAddressRef> {
        val byAddr = LinkedHashMap<String, TrustedAddressRef>()

        for (c in contacts) {
            val addr = c.resolvedAddress?.trim()?.takeIf { SolanaMath.isValidBase58Address(it) }
                ?: c.addressOrDomain.trim().takeIf { SolanaMath.isValidBase58Address(it) }
                ?: continue
            byAddr[addr] = TrustedAddressRef(
                address = addr,
                label = c.name.trim().ifBlank { "Saved contact" },
                isContact = true,
            )
        }

        if (!ownWallet.isNullOrBlank() && ownWallet.length in 32..44 && !byAddr.containsKey(ownWallet)) {
            byAddr[ownWallet] = TrustedAddressRef(
                address = ownWallet,
                label = "Your own wallet",
                isContact = false,
            )
        }

        for (w in watchedWallets) {
            val addr = w.address.trim()
            if (addr.length in 32..44 && !byAddr.containsKey(addr)) {
                byAddr[addr] = TrustedAddressRef(
                    address = addr,
                    label = w.label.trim().ifBlank { "Watched wallet" },
                    isContact = false,
                )
            }
        }

        // Only trust counterparties from outgoing SENDs or meaningful incoming transfers
        // so incoming dust-poisoning spam (< 0.005 SOL / < $1) or $0 spam tokens NEVER pollute the trusted list!
        for (tx in ownHistory) {
            val cp = tx.counterparty?.trim() ?: continue
            if (!SolanaMath.isValidBase58Address(cp) || cp == ownWallet) continue
            val isOutgoing = tx.kind == WalletTxKind.SEND
            val isSolReceive = tx.primarySymbol.equals("SOL", ignoreCase = true)
            val isMeaningfulReceive = tx.kind == WalletTxKind.RECEIVE &&
                ((tx.primaryUsdValue ?: 0.0) >= 1.0 || (isSolReceive && abs(tx.primaryDelta) >= 0.005))
            if (!isOutgoing && !isMeaningfulReceive) continue

            val existing = byAddr[cp]
            if (existing != null) {
                if (isOutgoing && !existing.isPriorRecipient) {
                    byAddr[cp] = existing.copy(isPriorRecipient = true)
                }
            } else {
                byAddr[cp] = TrustedAddressRef(
                    address = cp,
                    label = if (isOutgoing) "Recent recipient" else "Recent sender",
                    isContact = false,
                    isPriorRecipient = isOutgoing,
                )
            }
        }

        return byAddr.values.toList()
    }

    internal data class PoisonMatch(
        val ref: TrustedAddressRef,
        val prefixLen: Int,
        val suffixLen: Int,
    )

    internal fun findPoisoningMatch(
        candidate: String,
        trusted: List<TrustedAddressRef>,
    ): PoisonMatch? {
        val clean = candidate.trim()
        if (clean.length !in 32..44) return null
        // Exact match with a trusted wallet is NEVER poisoning!
        if (trusted.any { it.address == clean }) return null

        var best: PoisonMatch? = null
        for (ref in trusted) {
            val other = ref.address
            if (other == clean || other.length !in 32..44) continue
            val exactPref = commonPrefixLen(clean, other, ignoreCase = false)
            val exactSuff = commonSuffixLen(clean, other, ignoreCase = false)
            val ciPref = commonPrefixLen(clean, other, ignoreCase = true)
            val ciSuff = commonSuffixLen(clean, other, ignoreCase = true)

            val isPoisonLookalike =
                (exactPref >= 4 && exactSuff >= 4) ||
                    (exactPref >= 5 && exactSuff >= 3) ||
                    (exactPref >= 3 && exactSuff >= 5) ||
                    (ciPref >= 4 && ciSuff >= 4)

            if (isPoisonLookalike) {
                val score = maxOf(exactPref + exactSuff, ciPref + ciSuff)
                val prevScore = best?.let { it.prefixLen + it.suffixLen } ?: -1
                if (score > prevScore) {
                    best = PoisonMatch(
                        ref = ref,
                        prefixLen = maxOf(exactPref, ciPref),
                        suffixLen = maxOf(exactSuff, ciSuff),
                    )
                }
            }
        }
        return best
    }

    private fun commonPrefixLen(a: String, b: String, ignoreCase: Boolean): Int {
        val limit = minOf(a.length, b.length)
        var i = 0
        while (i < limit && a[i].equals(b[i], ignoreCase = ignoreCase)) i++
        return i
    }

    private fun commonSuffixLen(a: String, b: String, ignoreCase: Boolean): Int {
        val limit = minOf(a.length, b.length)
        var i = 0
        while (i < limit && a[a.length - 1 - i].equals(b[b.length - 1 - i], ignoreCase = ignoreCase)) i++
        return i
    }

    fun evaluate(
        targetAddress: String,
        ownWallet: String?,
        trusted: List<TrustedAddressRef>,
        probe: OnChainRecipientAccountProbe?,
    ): SendFirewallReport {
        val clean = targetAddress.trim()
        if (!ownWallet.isNullOrBlank() && clean == ownWallet.trim()) {
            return SendFirewallReport(
                targetAddress = clean,
                status = SendFirewallStatus.BLOCKED_SELF_SEND,
                title = "Your own wallet",
                detail = "This is your connected wallet address. Enter a different recipient.",
                isHardBlocked = true,
            )
        }

        // 1. On-chain contract / burn-risk blocks ALWAYS take top priority (even if saved by mistake!)
        if (probe != null && probe.probeSucceeded && probe.exists) {
            if (probe.executable) {
                return SendFirewallReport(
                    targetAddress = clean,
                    status = SendFirewallStatus.BLOCKED_PROGRAM,
                    title = "Smart contract address blocked",
                    detail = "This is an executable Solana program, not a personal wallet. Sending funds here loses them permanently.",
                    isHardBlocked = true,
                )
            }
            val isTokenProgram = probe.ownerProgram == SPL_TOKEN_PROGRAM_ID ||
                probe.ownerProgram == TOKEN_2022_PROGRAM_ID
            if (isTokenProgram && probe.parsedType.equals("mint", ignoreCase = true)) {
                return SendFirewallReport(
                    targetAddress = clean,
                    status = SendFirewallStatus.BLOCKED_TOKEN_MINT,
                    title = "Token contract address blocked",
                    detail = "This is a Token Mint contract, not a wallet. Sending here permanently burns your funds.",
                    isHardBlocked = true,
                )
            }
            if (isTokenProgram && probe.parsedType.equals("account", ignoreCase = true)) {
                val owner = probe.tokenAccountOwner?.takeIf { it.length in 32..44 && it != clean }
                return SendFirewallReport(
                    targetAddress = clean,
                    status = SendFirewallStatus.BLOCKED_TOKEN_ACCOUNT,
                    title = "Token account pasted instead of wallet",
                    detail = if (owner != null) {
                        "This is a token sub-account (ATA), not a main wallet address. Switch to the owner wallet below."
                    } else {
                        "This is an SPL token sub-account, not a personal wallet address. Paste the recipient's main wallet instead."
                    },
                    suggestedOwnerWallet = owner,
                    isHardBlocked = true,
                )
            }
            if (!probe.ownerProgram.isNullOrBlank() && probe.ownerProgram != SYSTEM_PROGRAM_ID) {
                return SendFirewallReport(
                    targetAddress = clean,
                    status = SendFirewallStatus.BLOCKED_PDA,
                    title = "Program vault address blocked",
                    detail = "This account is controlled by a smart contract, not a personal wallet. Sending here can permanently lock funds.",
                    isHardBlocked = true,
                )
            }
        }

        // 2. Local Anti-Address-Poisoning check (runs BOTH online and offline!)
        val poison = findPoisoningMatch(clean, trusted)
        if (poison != null) {
            return SendFirewallReport(
                targetAddress = clean,
                status = SendFirewallStatus.DANGER_ADDRESS_POISONING,
                title = "Possible address poisoning",
                detail = "First ${poison.prefixLen} and last ${poison.suffixLen} characters mimic ${poison.ref.label}, but the middle differs. Scammers plant lookalike addresses in history.",
                poisonedLookalikeLabel = poison.ref.label,
                poisonedLookalikeAddress = poison.ref.address,
                poisonMatchPrefixLen = poison.prefixLen,
                poisonMatchSuffixLen = poison.suffixLen,
                isHardBlocked = false,
                requiresExplicitAck = true,
            )
        }

        // 3. Exact saved contact match
        val contact = trusted.firstOrNull { it.address == clean && it.isContact }
        val isUnfundedOnChain = probe != null && probe.probeSucceeded && !probe.exists && !probe.hasPastTransactions
        if (contact != null) {
            return SendFirewallReport(
                targetAddress = clean,
                status = SendFirewallStatus.SAFE_CONTACT,
                title = "Saved contact: ${contact.label}",
                detail = if (isUnfundedOnChain) {
                    "Matched in your Address Book. Wallet has 0 SOL on-chain yet."
                } else {
                    "Verified exact match in your Address Book."
                },
                matchedContactName = contact.label,
                minRentSolRequired = if (isUnfundedOnChain) MIN_NEW_ACCOUNT_RENT_SOL else null,
            )
        }

        // 4. Offline / probe failed -> NEVER show fake green!
        if (probe == null || !probe.probeSucceeded) {
            return SendFirewallReport(
                targetAddress = clean,
                status = SendFirewallStatus.CAUTION_UNVERIFIED_OFFLINE,
                title = "Could not verify on-chain",
                detail = "No local poisoning match found, but on-chain wallet check is unavailable right now. Double-check the full address.",
            )
        }

        // 5. Unfunded / Brand-new 0-SOL 0-tx wallet
        if (!probe.exists && !probe.hasPastTransactions) {
            return SendFirewallReport(
                targetAddress = clean,
                status = SendFirewallStatus.CAUTION_UNFUNDED_WALLET,
                title = "New or empty wallet",
                detail = "0 SOL balance and no past transactions on Solana. Verify the address carefully or send a small test first.",
                minRentSolRequired = MIN_NEW_ACCOUNT_RENT_SOL,
            )
        }

        // 6. Active verified SystemProgram wallet
        val prior = trusted.firstOrNull { it.address == clean && it.isPriorRecipient }
        return SendFirewallReport(
            targetAddress = clean,
            status = SendFirewallStatus.SAFE_KNOWN_WALLET,
            title = if (prior != null) "Previously sent wallet" else "Active Solana wallet",
            detail = if (prior != null) {
                "Verified personal wallet you have sent to before."
            } else {
                "Verified personal Solana wallet on-chain."
            },
        )
    }
}
