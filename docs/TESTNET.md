# Pip’s testnet lab

The standard APK works without this lab. Studio adds one bonus per island. Never use a mainnet wallet or personal funds for this exercise.

## Reproduce the test

Use two disposable **testnet** wallets. One receives in zecd, the other scans the phone’s QR. The reference receiver used [zecd 0.11.0-rc1 at 1b2fff9](https://github.com/zecrocks/zecd/tree/1b2fff9c69e26136b3182ced746b10f8ec5f8078) built with Rust 1.97 and Cargo’s locked dependency list. Use the wallet project’s instructions to initialize an isolated testnet data directory with account 0. Keep seeds, logs and RPC cookies outside this project. The reference wallet command after initialization was

```sh
zecd --datadir "$HOME/.pip-lab/merchant" --testnet --server zecrocks --rpcbind 127.0.0.1 --rpcport 19232
```

Keep this running. Wait for sync. On the same developer machine, with Python 3.11+ and a single authorized Android device or emulator attached, run from the project root

```sh
umask 077
mkdir -p "$HOME/.pip-lab"
export ZECD_COOKIE="$HOME/.pip-lab/merchant/.cookie"
export PIP_MODE=local PIP_PORT=18787
export PIP_DB="$HOME/.pip-lab/local.sqlite"
adb reverse tcp:8787 tcp:18787
python3 adventures/service.py
```

The service binds only to loopback. In another terminal install Zecagotchi-Studio-1.1.apk, or build it with

```sh
./gradlew :app:assembleDebug -PquestApi=http://127.0.0.1:8787
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.zecagotchi.studio/com.solagotchi.MainActivity
```

1. Select **Island → Stories → The lost island → Bonus story**. Expect a fresh single-recipient testnet request for 0.001 TAZ and a PIP order memo. Verify all fields before confirming anything in the external wallet.
2. With a separate disposable test wallet and faucet coins, pay the exact request once, including the memo. If the wallet drops the memo or does not support testnet, cancel.
3. Tap **Check status**. A matching unconfirmed payment waits for a block. If the wallet has not synced, wait and check again. Never send a second payment to fix a delay. Keep the order available via **Resume adventure order**.
4. After a matching mined receive with at least one confirmation, local mode delivers *The invisible post*. The story is stored on device for offline replay. Reopen it without paying again. Neither XP nor outfits require payment.
5. End the service and test wallets when finished. Remove the USB tunnel with `adb reverse --remove tcp:8787`.

<p><img src="screens/receipt.png" width="30%" alt="Confirmed testnet story pass"> <img src="screens/story.png" width="30%" alt="The invisible post"> <img src="screens/end.png" width="30%" alt="Bonus chapter complete"></p>

## Payment boundary

The Android app hands a request to an external wallet or shows a QR. Tapping a button, opening a wallet and returning to Android never count as proof. The service checks its own synced testnet wallet and the latest 500 wallet entries. It matches the receive category, Orchard or Ironwood pool, receiver diversifier index, memo, exact zatoshis, non-change flag, mined status, confirmations and transaction identifier. A transaction can unlock only one order. This demo requires one transaction per order. No batching, partial payments or automatic refund workflow.

The service operator can see the incoming note and stores the receiver, order reference, timestamp, theme, matched transaction identifier, provider job and delivered chapter in a local SQLite database. The order ID acts as a bearer secret. The phone keeps the open order in private preferences until delivery or deliberate discard. The chapter stays in app storage. Clearing storage can lose the order. No sender address is required by the game. Wallets and their network providers may observe their own metadata. Avoid personal details in QR codes, including the memo.

This is a single-user lab. Do not expose it to the public internet. A hosted service would need authentication, abuse limits, management of stuck orders, encrypted storage, reorg handling and monitoring.

## Optional Overpay integration

### One live run on 19 December 2026

The signed Studio app displayed a request for **0.001 TAZ** on Android 15. A separate disposable testnet wallet paid it. After a matching mined note, the local service ordered one branching story via [Overpay inference](https://overpay.com/docs/services/inference). The request used GPT-5 mini. It consumed **$0.005279** of the operator’s credits from a $0.10 authorization. The player paid only in test coins. No private key or receipt is included here.

<p>
  <img src="screens/studio-receipt.png" width="30%" alt="Confirmed testnet payment and Read now button">
  <img src="screens/studio-choice.png" width="30%" alt="Pip deciding whether to protect a neighbor’s privacy">
  <img src="screens/studio-ending.png" width="30%" alt="One of four generated endings">
</p>

**What needed intervention.** The original code read the wrong field in the [order response](https://overpay.com/docs/reference/objects#createorderresponse). The operator retrieved the single existing order and associated it with its pending receipt. The corrected adapter fetched the live result, validated it and delivered *Pip's Midnight Signal* to Studio. The story was played to an ending. After a force stop and relaunch with the checkout service off, **Island → Stories → Read again** opened the saved story without a new charge.

The updated code reads the order from `data.id` and the story from `data.delivered_content`. A new order gets an independent random provider session label. After a lost response, the service looks up that label with a read-only request and accepts only a single matching listing and session. The updated creation and recovery code has offline contract tests. No second metered order was placed to test it live.

### Running your own chapter

For an authorized metered test, use a new test order on an unplayed island. Restart the server with the following changes to the earlier environment

```sh
export PIP_MODE=overpay
export OVERPAY_KEY_FILE="$HOME/.pip-lab/overpay.key"
export PIP_DB="$HOME/.pip-lab/overpay.sqlite"
adb reverse tcp:8787 tcp:18787
python3 adventures/service.py
```

Keep the developer key in that file with permissions 0600. In version 1.1 the service builds a prompt from the theme and fixed game categories for growth stage, companion, mood and previous story choice. Only the matching testnet receipt triggers inference. This new personalization has been tested with a mock provider. The live run above used version 1.0. It does not include wallet data, order memo, device identifiers, pet name or free-form player text in the prompt. It requests a 10 US cent authorization limit per provider order, using merchant credits. This limit is separate from the TAZ test payment. A completed response must contain three scenes and four endings. If no unique order can be recovered, keep the receipt and reconcile it manually. Never create a replacement order to resolve a timeout. Do not use local mode as evidence of successful AI generation.
