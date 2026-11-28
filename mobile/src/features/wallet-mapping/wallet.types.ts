export type Wallet = {
    id: string;
    name: string;
    type: "BANK" | "EWALLET" | "CASH";
    currency: string;
    isArchived: boolean;
    balance: number;
};