export type NotificationSource = "VIETCOMBANK" | "MBBANK" | "MOMO";

export type NotificationQueueStatus =
  | "PENDING"
  | "WAITING_WALLET"
  | "SENDING"
  | "RETRY_WAIT"
  | "AUTH_REQUIRED"
  | "SENT"
  | "SENT_DUPLICATE"
  | "DELIVERED_REJECTED"
  | "DEAD_LETTER";

export type QueueCounts = Record<NotificationQueueStatus, number>;

export type WalletMappings = Partial<Record<NotificationSource, string>>;

export type SetWalletMappingResult = {
  source: NotificationSource;
  walletId: string;
  promotedCount: number;
};

export type QueuedObservation = {
  id: number;
  attemptCount: number;
  walletId: string;
  source: NotificationSource;
  channel: "ANDROID_NOTIFICATION";
  sourceMessageId: string;
  rawText: string;
  rawPayloadJson: string;
  observedAt: string;
};

type QueueCompletionFields = {
  httpStatus?: number | null;
  errorCode?: string | null;
  serverObservationId?: string | null;
};

export type QueueCompletionOutcome = QueueCompletionFields &
  (
    | {
      status: "RETRY_WAIT";
      nextAttemptAt: string;
    }
    | {
      status: Exclude<
        NotificationQueueStatus,
        "PENDING" | "SENDING" | "RETRY_WAIT"
      >;
      nextAttemptAt?: null;
    }
  );

export type NotificationListenerNativeModule = {
  getModuleName(): string;

  pingAsync(): Promise<boolean>;

  isNotificationAccessEnabledAsync(): Promise<boolean>;

  openNotificationAccessSettingsAsync(): Promise<boolean>;

  getCollectionPausedAsync(): Promise<boolean>;

  setCollectionPausedAsync(paused: boolean): Promise<boolean>;

  setWalletMappingAsync(
    source: NotificationSource,
    walletId: string,
  ): Promise<SetWalletMappingResult>;

  getWalletMappingsAsync(): Promise<WalletMappings>;

  clearWalletMappingAsync(
    source: NotificationSource,
  ): Promise<{ source: NotificationSource; demotedCount: number }>;

  getQueueCountsAsync(): Promise<QueueCounts>;

  claimQueueBatchAsync(limit: number): Promise<QueuedObservation[]>;

  completeQueueItemAsync(
    id: number,
    attemptCount: number,
    outcome: QueueCompletionOutcome,
  ): Promise<boolean>;

  recoverStaleSendingAsync(): Promise<number>;

  resumeAuthRequiredAsync(): Promise<number>;
};
