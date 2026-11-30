import { parseTransaction } from "../backend/src/parser/parser";
import { ParseInput, ParsedTransaction } from "../backend/src/parser/types";

type Case = {
  name: string;
  input: ParseInput;
  expected: ParsedTransaction;
};

const cases: Case[] = [
  {
    name: "VCB notification OUT lấy số tiền có dấu, không lấy nhầm số dư",
    input: {
      source: "VIETCOMBANK",
      channel: "ANDROID_NOTIFICATION",
      rawText:
        "Số dư TK VCB 9000000001 -106,000 VND lúc 27-10-2026 18:47:46. Số dư 2,500,000 VND. Ref Ecom.EW26102700000001.MOMO.0900000001.CashIn.SYNTHETIC",
      observedAt: "2026-10-27T18:47:50+07:00",
    },
    expected: {
      amount: 106000,
      direction: "OUT",
      transaction_time: "2026-10-27T18:47:46+07:00",
      reference_code: "Ecom.EW26102700000001",
      merchant_name: "MOMO",
      counterparty_account: null,
      parser_rule: "vcb-notification-v1",
    },
  },
  {
    name: "VCB email OUT đọc biên lai chuyển tiền",
    input: {
      source: "VIETCOMBANK",
      channel: "EMAIL",
      rawText:
        "Biên lai chuyển tiền qua tài khoản (Payment Receipt)\nNgày, giờ giao dịch Trans. Date, Time: 10:51 Thứ Tư 14/10/2026\nSố lệnh giao dịch Order Number: 90000000001\nTài khoản nguồn Debit Account: 9000000001\nTên người chuyển tiền Remitter’s name: NGUYEN VAN A\nTài khoản người hưởng Credit Account: 9000000002\nTên người hưởng Beneficiary Name: NGUYEN VAN B\nTên ngân hàng hưởng Beneficiary Bank Name: Ngân hàng Kỹ thương Việt Nam\nSố tiền Amount: 40,000 VND\nNội dung chuyển tiền Details of Payment: Synthetic transfer",
      observedAt: "2026-10-14T10:51:43+07:00",
    },
    expected: {
      amount: 40000,
      direction: "OUT",
      transaction_time: "2026-10-14T10:51:00+07:00",
      reference_code: "90000000001",
      merchant_name: "NGUYEN VAN B",
      counterparty_account: "9000000002",
      parser_rule: "vcb-email-v1",
    },
  },
  {
    name: "MB Bank OUT lấy số tiền giao dịch, không lấy nhầm số dư",
    input: {
      source: "MBBANK",
      channel: "ANDROID_NOTIFICATION",
      rawText:
        "Thông báo biến động số dư\nTK 90xxx001|GD: -140,000VND 04/10/26 21:05 |SD: 9,862,120VND|DEN: CUA HANG ABC - PMC2600000000000001|ND: NGUYEN VAN A chuyen tien",
      observedAt: "2026-10-04T21:05:10+07:00",
    },
    expected: {
      amount: 140000,
      direction: "OUT",
      transaction_time: "2026-10-04T21:05:00+07:00",
      reference_code: "PMC2600000000000001",
      merchant_name: "CUA HANG ABC",
      counterparty_account: null,
      parser_rule: "mbbank-notification-v1",
    },
  },
  {
    name: "MB Bank IN đọc mã CoD và không lấy nhầm số dư",
    input: {
      source: "MBBANK",
      channel: "ANDROID_NOTIFICATION",
      rawText:
        "Thông báo biến động số dư\nTK 90xxx001|GD: +654,650VND 28/10/26 12:20 |SD: 786,650VND|ND: Giaohangtietkiem chuyen tien CoD 28 10 2026 S90000001 BC9000000009 S90000001 281026",
      observedAt: "2026-10-28T12:20:05+07:00",
    },
    expected: {
      amount: 654650,
      direction: "IN",
      transaction_time: "2026-10-28T12:20:00+07:00",
      reference_code: "BC9000000009",
      merchant_name: "GIAOHANGTIETKIEM",
      counterparty_account: null,
      parser_rule: "mbbank-notification-v1",
    },
  },
  {
    name: "MoMo OUT dựa trên từ khóa đã thanh toán",
    input: {
      source: "MOMO",
      channel: "ANDROID_NOTIFICATION",
      rawText:
        "Bạn đã thanh toán 89.000đ cho CUA HANG XYZ lúc 18:15 30/10/2026. Mã giao dịch: 123456789012",
      observedAt: "2026-10-30T18:15:10+07:00",
    },
    expected: {
      amount: 89000,
      direction: "OUT",
      transaction_time: "2026-10-30T18:15:00+07:00",
      reference_code: "123456789012",
      merchant_name: "CUA HANG XYZ",
      counterparty_account: null,
      parser_rule: "momo-v1",
    },
  },
  {
    name: "MoMo IN dựa trên từ khóa nhận được và fallback observedAt",
    input: {
      source: "MOMO",
      channel: "ANDROID_NOTIFICATION",
      rawText: "Bạn nhận được 500.000đ từ NGUYEN VAN B",
      observedAt: "2026-10-30T19:20:30+07:00",
    },
    expected: {
      amount: 500000,
      direction: "IN",
      transaction_time: "2026-10-30T19:20:30+07:00",
      reference_code: null,
      merchant_name: "NGUYEN VAN B",
      counterparty_account: null,
      parser_rule: "momo-v1",
    },
  },
];

describe.each(cases)("$name", ({ input, expected }) => {
  test("bóc tách đúng giao dịch", () => {
    expect(parseTransaction(input)).toEqual(expected);
  });
});

test.each([
  ["quảng cáo", "MoMo tặng bạn voucher trị giá 500.000đ"],
  ["OTP", "Mã OTP 123456 dùng để xác nhận giao dịch 500.000đ. Không cung cấp cho người khác."],
  ["bảo trì", "MoMo đang bảo trì hệ thống giao dịch 500.000đ. Vui lòng thử lại sau."],
])("không nhận nhầm tin %s thành giao dịch", (_name, rawText) => {
  expect(() =>
    parseTransaction({
      source: "MOMO",
      channel: "ANDROID_NOTIFICATION",
      rawText,
      observedAt: "2026-10-30T20:00:00+07:00",
    }),
  ).toThrow("UNSUPPORTED_FORMAT");
});
