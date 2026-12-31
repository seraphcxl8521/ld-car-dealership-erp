#!/usr/bin/env python3
"""Deterministic generator for the expanded demo seed fragments.

Emits:
  db/seed/demo/parts/10-tenant-a.sql   (tenant 1001, full-year 2026 expansion)
  db/seed/demo/parts/20-tenant-b.sql   (tenant 1002, full-year 2026 expansion)
  db/seed/demo/parts/30-analytics.sql  (ana_* 2026 full-year snapshots for both tenants)

Run from repo root: python3 scripts/generate-demo-seed.py
"""
import datetime as dt
import json
import os
import random

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PARTS = os.path.join(ROOT, "backend/erp-bootstrap/src/main/resources/db/seed/demo/parts")

rng = random.Random(20261231)

PW = "$2a$10$EeSibFCDRCqwdhQvcxq8Oufo/i58vMWnXKHFufk5dDilGyGcKIbsa"


def q(s):
    return "'" + str(s).replace("\\", "\\\\").replace("'", "''") + "'"


def v(x):
    if x is None:
        return "NULL"
    if isinstance(x, bool):
        return "TRUE" if x else "FALSE"
    if isinstance(x, (int, float)):
        return str(x)
    if isinstance(x, dt.datetime):
        return q(x.strftime("%Y-%m-%d %H:%M:%S"))
    if isinstance(x, dt.date):
        return q(x.strftime("%Y-%m-%d"))
    if isinstance(x, (dict, list)):
        return q(json.dumps(x, ensure_ascii=False))
    return q(x)


def T(month, day, hour=9, minute=0, year=2026):
    return dt.datetime(year, month, day, hour, minute, 0)


def D(month, day, year=2026):
    return dt.date(year, month, day)


class Out:
    def __init__(self):
        self.lines = []

    def ins(self, table, cols, rows):
        rows = [r for r in rows if r]
        if not rows:
            return
        self.lines.append(f"INSERT INTO {table} ({', '.join(cols)}) VALUES")
        vals = []
        for r in rows:
            if isinstance(r, dict):
                vals.append("(" + ", ".join(v(r.get(c)) for c in cols) + ")")
            else:
                vals.append("(" + ", ".join(v(x) for x in r) + ")")
        self.lines.append(",\n".join(vals) + ";\n")

    def comment(self, text):
        self.lines.append(f"-- {text}\n")

    def dump(self, path):
        with open(path, "w", encoding="utf-8") as f:
            f.write("\n".join(self.lines))


# ---------------------------------------------------------------------------
# Stock ledger for new quick-service warehouses (FIFO batches + txns)
# ---------------------------------------------------------------------------
class Ledger:
    def __init__(self, tenant, batch_base, txn_base):
        self.tenant = tenant
        self.next_batch = batch_base
        self.next_txn = txn_base
        self.batches = []
        self.txns = []
        self.state = {}   # (wh, sku) -> [batch dicts]
        self.bal = {}
        self.last_out = {}

    def _key(self, wh, sku):
        return (wh, sku)

    def add_batch(self, store, wh, sku, qty, cost, when, batch_no, source_type="PURCHASE_IN",
                  source_biz_id=1, biz_type="PART_PURCHASE", biz_id=1, biz_no=None, txn_type=None):
        key = self._key(wh, sku)
        bid = self.next_batch
        self.next_batch += 1
        b = dict(id=bid, tenant_id=self.tenant, store_id=store, warehouse_id=wh, part_sku_id=sku,
                 batch_no=batch_no, source_type=source_type, source_biz_id=source_biz_id,
                 initial_qty=qty, remaining_qty=qty, unit_cost_cents=cost, received_at=when,
                 created_at=when, updated_at=when)
        self.batches.append(b)
        self.state.setdefault(key, []).append(b)
        self.bal[key] = self.bal.get(key, 0) + qty
        if txn_type is not None:
            self._txn(store, wh, sku, bid, txn_type, "IN", qty, cost, when, biz_type, biz_id, biz_no)
        return b

    def _txn(self, store, wh, sku, bid, txn_type, direction, qty, unit_cost, when, biz_type, biz_id, biz_no=None, biz_line_id=None):
        key = self._key(wh, sku)
        tid = self.next_txn
        self.next_txn += 1
        self.txns.append(dict(id=tid, tenant_id=self.tenant, store_id=store, warehouse_id=wh,
                              part_sku_id=sku, batch_id=bid, txn_type=txn_type, direction=direction,
                              qty=qty, unit_cost_cents=unit_cost, total_cost_cents=qty * unit_cost,
                              balance_after_qty=self.bal.get(key, 0), biz_type=biz_type, biz_id=biz_id,
                              biz_line_id=biz_line_id, ref_txn_id=None, biz_no=biz_no,
                              created_at=when, updated_at=when))
        if direction == "OUT":
            self.last_out[key] = when

    def issue(self, store, wh, sku, qty, when, txn_type, biz_type, biz_id, biz_no=None, biz_line_id=None):
        """Consume qty FIFO, emitting one OUT txn per touched batch."""
        key = self._key(wh, sku)
        need = qty
        consumed = []
        for b in self.state.get(key, []):
            if need <= 0:
                break
            if b["remaining_qty"] <= 0:
                continue
            take = min(need, b["remaining_qty"])
            b["remaining_qty"] -= take
            need -= take
            consumed.append((b, take))
        if need > 0:
            raise RuntimeError(f"insufficient stock wh={wh} sku={sku} need={need}")
        self.bal[key] = self.bal.get(key, 0) - qty
        for b, take in consumed:
            self._txn(store, wh, sku, b["id"], txn_type, "OUT", take, b["unit_cost_cents"], when,
                      biz_type, biz_id, biz_no, biz_line_id)
        return sum(take * b["unit_cost_cents"] for b, take in consumed)

    def adjust(self, store, wh, sku, diff, when, ref_cost, biz_type, biz_id, biz_no=None):
        if diff < 0:
            return self.issue(store, wh, sku, -diff, when, "STOCK_ADJUST", biz_type, biz_id, biz_no)
        if diff > 0:
            b = self.add_batch(store, wh, sku, diff, ref_cost, when, f"B-ADJ-{self.next_batch}",
                               source_type="ADJUST_IN", source_biz_id=biz_id, biz_type=biz_type,
                               biz_id=biz_id, biz_no=biz_no, txn_type="STOCK_ADJUST")
            return diff * ref_cost
        return 0

    def stock_rows(self, stock_id_start, min_safety=2, recent=None):
        recent = recent or dt.datetime(2026, 12, 20, 18, 0, 0)
        rows = []
        sid = stock_id_start
        for (wh, sku), blist in sorted(self.state.items()):
            on_hand = sum(b["remaining_qty"] for b in blist)
            if on_hand <= 0:
                continue
            cost = sum(b["remaining_qty"] * b["unit_cost_cents"] for b in blist)
            store = blist[0]["store_id"]
            last_out = self.last_out.get((wh, sku))
            last_out_val = max(last_out, recent) if last_out else recent
            rows.append(dict(id=sid, tenant_id=self.tenant, store_id=store, warehouse_id=wh,
                             part_sku_id=sku, on_hand_qty=on_hand, reserved_qty=0, available_qty=on_hand,
                             total_cost_cents=cost, min_safety_qty=min_safety, max_safety_qty=60,
                             last_outbound_at=last_out_val, is_frozen=False, version=0,
                             created_at=dt.datetime(2026, 1, 5, 9, 0, 0), updated_at=recent))
            sid += 1
        return rows


# ---------------------------------------------------------------------------
# Tenant 1001 context
# ---------------------------------------------------------------------------
A = dict(
    tenant=1001,
    stores=[1101, 1102, 1103],
    store_names={1101: "A1 旗舰店", 1102: "A2 城东店", 1103: "A3 城西店"},
    users=dict(admin=3001, sales1=3002, cashier1=3003, gm=3005, gfinance=3006, sa1=3011,
               tech1=3012, qc1=3013, parts1=3014, aftmgr1=3015, parts2=3016, aftmgr2=3017,
               salesmgr1=3018, hradmin=3021, storehr1=3022,
               disabled=3031, resigned=3032, parts3=3033, sa3=3034, cashier3=3035, sales2=3036),
    roles=dict(admin=2001, sales=2002, store_fin=2003, gm=2005, gfin=2006, sa=2011, tech=2012,
               qc=2013, keeper=2014, aftmgr=2015, salesmgr=2016, hr_admin=2021, store_hr=2022,
               region=2023),
    brands=dict(lynkco=3501, zeekr=3502, geely=3503, bmw=3504, benz=3505, audi=3506, volvo=3507, cadillac=3508),
    customers=[6001, 6002, 6003, 6011, 6012, 6013, 6014, 6015, 6016, 6017],
    suppliers=[6201, 6202, 6203, 6211, 6212, 6213],
    warehouses=dict(a1=5501, a2=5502, a1_low=5503, a1q=5504, a2q=5505),
)
B = dict(
    tenant=1002,
    stores=[1201, 1202],
    store_names={1201: "B1 北方店", 1202: "B2 滨海店"},
    users=dict(sales1=3004, admin=3101, cashier1=3102, gm=3103, gfinance=3104, sa1=3105,
               tech1=3106, qc1=3107, parts1=3108, aftmgr1=3109, salesmgr1=3110, hradmin=3111,
               storehr1=3112, parts2=3113),
    roles=dict(admin=2101, sales=2004, store_fin=2102, gm=2103, gfin=2104, sa=2105, tech=2106,
               qc=2107, keeper=2108, aftmgr=2109, salesmgr=2110, hr_admin=2111, store_hr=2112),
    brands=dict(lynkco=3511, geely=3512, bmw=3513),
    customers=[6101, 6151, 6152, 6153, 6154, 6155, 6156, 6157, 6158, 6159],
    suppliers=[6251, 6252],
    warehouses=dict(b1=5551, b1q=5552, b2=5553, b2q=5554),
)


# ---------------------------------------------------------------------------
# Shared helpers for both tenants
# ---------------------------------------------------------------------------
def gen_org_master(o, cfg, scale, ids):
    """Roles/users/permissions/master data/brands/SKUs/customers."""
    tenant = cfg["tenant"]
    t = 1  # base time
    created = "2026-01-05 09:00:00"

    if tenant == 1001:
        o.ins("sys_role", ["id", "tenant_id", "role_code", "role_name", "data_scope", "created_at", "updated_at"], [
            (2023, tenant, "REGION_DIRECTOR", "大区总监", "REGION", created, created),
        ])
        o.ins("sys_permission", ["id", "tenant_id", "perm_code", "perm_name", "created_at", "updated_at"], [
            (2941, tenant, "analytics:operating:view", "查看经营分析", created, created),
            (2942, tenant, "analytics:finance:view", "查看财务分析", created, created),
            (2943, tenant, "finance:refund:manage", "管理退款单", created, created),
            (2944, tenant, "crm:lead:manage", "管理线索", created, created),
        ])
        o.ins("sys_user", ["id", "tenant_id", "username", "password_hash", "real_name", "primary_store_id", "status", "created_at", "updated_at"], [
            (3031, tenant, "disabled-a", PW, "停用账号", 1101, "DISABLED", T(1, 8), T(1, 8)),
            (3032, tenant, "resigned-a", PW, "离职账号", 1101, "RESIGNED", T(1, 8), T(6, 30)),
            (3033, tenant, "parts-a3", PW, "A3 库管", 1103, "ACTIVE", T(1, 8), T(1, 8)),
            (3034, tenant, "sa-a3", PW, "A3 服务顾问", 1103, "ACTIVE", T(1, 8), T(1, 8)),
            (3035, tenant, "cashier-a3", PW, "A3 出纳", 1103, "ACTIVE", T(1, 8), T(1, 8)),
            (3036, tenant, "sales-a2", PW, "A2 销售顾问", 1102, "ACTIVE", T(1, 8), T(1, 8)),
        ])
        o.ins("sys_user_role", ["id", "tenant_id", "user_id", "role_id", "scope_store_id", "created_at", "updated_at"], [
            (3131, tenant, 3031, 2002, 1101, created, created),
            (3132, tenant, 3032, 2002, 1101, created, created),
            (3133, tenant, 3033, 2014, 1103, created, created),
            (3134, tenant, 3034, 2011, 1103, created, created),
            (3135, tenant, 3035, 2003, 1103, created, created),
            (3136, tenant, 3036, 2002, 1102, created, created),
        ])
        o.ins("mst_brand", ["id", "tenant_id", "brand_code", "brand_name", "brand_scope", "logo_url", "sort_order", "status", "created_at", "updated_at"], [
            (3506, tenant, "AUDI", "奥迪", "VEHICLE", None, 6, "ACTIVE", T(1, 5), T(1, 5)),
            (3507, tenant, "VOLVO", "沃尔沃", "VEHICLE", None, 7, "ACTIVE", T(1, 5), T(1, 5)),
            (3508, tenant, "CADILLAC", "凯迪拉克", "VEHICLE", None, 8, "ACTIVE", T(1, 5), T(1, 5)),
        ])
        o.ins("mst_vehicle_spu", ["id", "tenant_id", "brand_id", "spu_code", "spu_name", "body_type", "segment", "status", "created_at", "updated_at"], [
            (3606, tenant, 3506, "SPU-AUDI-A4L", "奥迪 A4L", "SEDAN", "B", "ACTIVE", T(1, 5), T(1, 5)),
            (3607, tenant, 3507, "SPU-VOLVO-XC60", "沃尔沃 XC60", "SUV", "C", "ACTIVE", T(1, 5), T(1, 5)),
            (3608, tenant, 3508, "SPU-CADILLAC-LYRIQ", "凯迪拉克 锐歌", "SUV", "C", "ACTIVE", T(1, 5), T(1, 5)),
        ])
        o.ins("mst_vehicle_sku", ["id", "tenant_id", "spu_id", "sku_code", "sku_name", "model_year", "fuel_type", "trim_name", "spec_json", "msrp_cents", "min_retail_price_cents", "max_retail_price_cents", "approval_status", "status", "created_at", "updated_at"], [
            (4021, tenant, 3601, "LYNKCO-03-2025-15TD", "领克 03 2025 1.5TD 劲Pro", 2025, "ICE", "劲Pro", None, 15000000, 13500000, 15000000, "APPROVED", "ACTIVE", T(1, 6), T(1, 6)),
            (4022, tenant, 3601, "LYNKCO-03PLUS-2026", "领克 03+ 2026 2.0TD 四驱", 2026, "ICE", "03+", None, 19500000, 17500000, 19500000, "PENDING_APPROVAL", "ACTIVE", T(1, 6), T(1, 6)),
            (4023, tenant, 3602, "ZEEKR-001-2026-YOU", "极氪 001 2026 YOU 版", 2026, "EV", "YOU 版", None, 29900000, 28000000, 29900000, "APPROVED", "ACTIVE", T(1, 6), T(1, 6)),
            (4024, tenant, 3602, "ZEEKR-001-2025-ME", "极氪 001 2025 ME 版", 2025, "EV", "ME 版", None, 25000000, 23500000, 25000000, "APPROVED", "INACTIVE", T(1, 6), T(1, 6)),
            (4025, tenant, 3603, "GEELY-XINGYUE-2026-4WD", "吉利 星越L 2026 2.0T 四驱旗舰型", 2026, "ICE", "四驱旗舰型", None, 17500000, 15800000, 17500000, "APPROVED", "ACTIVE", T(1, 6), T(1, 6)),
            (4026, tenant, 3603, "GEELY-XINGYUE-2025-HEV", "吉利 星越L 2025 1.5T 智擎", 2025, "HEV", "智擎", None, 15500000, 14000000, 15500000, "APPROVED", "STOP_PURCHASE", T(1, 6), T(1, 6)),
            (4027, tenant, 3604, "BMW-330LI-2026", "宝马 330Li 2026 M 运动曜夜套装", 2026, "ICE", "M 运动曜夜", None, 37000000, 32000000, 37000000, "APPROVED", "ACTIVE", T(1, 6), T(1, 6)),
            (4028, tenant, 3604, "BMW-320LI-2025", "宝马 320Li 2025 豪华设计套装", 2025, "ICE", "豪华设计", None, 32000000, 28000000, 32000000, "APPROVED", "INACTIVE", T(1, 6), T(1, 6)),
            (4029, tenant, 3605, "BENZ-C300L-2026", "奔驰 C 300 L 2026 豪华版", 2026, "ICE", "豪华版", None, 39000000, 34000000, 39000000, "APPROVED", "ACTIVE", T(1, 6), T(1, 6)),
            (4030, tenant, 3605, "BENZ-C200L-2025", "奔驰 C 200 L 2025 运动版", 2025, "ICE", "运动版", None, 33000000, 29500000, 33000000, "DRAFT", "ACTIVE", T(1, 6), T(1, 6)),
            (4031, tenant, 3606, "AUDI-A4L-2026-40TFSI", "奥迪 A4L 2026 40 TFSI 豪华动感型", 2026, "ICE", "豪华动感型", None, 34800000, 30500000, 34800000, "APPROVED", "ACTIVE", T(1, 6), T(1, 6)),
            (4032, tenant, 3606, "AUDI-A4L-2026-45TFSI", "奥迪 A4L 2026 45 TFSI quattro 尊享型", 2026, "ICE", "尊享型", None, 38500000, 34000000, 38500000, "APPROVED", "ACTIVE", T(1, 6), T(1, 6)),
            (4033, tenant, 3606, "AUDI-A4L-2025-40TFSI", "奥迪 A4L 2025 40 TFSI 时尚型", 2025, "ICE", "时尚型", None, 33500000, 29500000, 33500000, "APPROVED", "INACTIVE", T(1, 6), T(1, 6)),
            (4034, tenant, 3607, "VOLVO-XC60-2026-B5-MOMENTUM", "沃尔沃 XC60 2026 B5 智逸豪华版", 2026, "ICE", "智逸豪华版", None, 39900000, 35000000, 39900000, "APPROVED", "ACTIVE", T(1, 6), T(1, 6)),
            (4035, tenant, 3607, "VOLVO-XC60-2026-B5-INSCRIPTION", "沃尔沃 XC60 2026 B5 智雅运动版", 2026, "ICE", "智雅运动版", None, 42900000, 38000000, 42900000, "APPROVED", "ACTIVE", T(1, 6), T(1, 6)),
            (4036, tenant, 3607, "VOLVO-XC60-2025-B5", "沃尔沃 XC60 2025 B5 智远版", 2025, "ICE", "智远版", None, 38900000, 34500000, 38900000, "PENDING_APPROVAL", "ACTIVE", T(1, 6), T(1, 6)),
            (4037, tenant, 3608, "CADILLAC-LYRIQ-2026-RWD", "凯迪拉克 锐歌 2026 后驱长续航版", 2026, "EV", "后驱长续航", None, 43900000, 39000000, 43900000, "APPROVED", "STOP_PURCHASE", T(1, 6), T(1, 6)),
            (4038, tenant, 3608, "CADILLAC-LYRIQ-2025-RWD", "凯迪拉克 锐歌 2025 后驱标准续航版", 2025, "EV", "后驱标准续航", None, 39900000, 36000000, 39900000, "APPROVED", "INACTIVE", T(1, 6), T(1, 6)),
            (4039, tenant, 3608, "CADILLAC-LYRIQ-2026-AWD", "凯迪拉克 锐歌 2026 四驱高性能版", 2026, "EV", "四驱高性能", None, 48900000, 43500000, 48900000, "DRAFT", "ACTIVE", T(1, 6), T(1, 6)),
        ])
        o.ins("mst_part_spu", ["id", "tenant_id", "brand_id", "spu_code", "spu_name", "category_code", "is_accessory", "unit", "common_spec_json", "status", "created_at", "updated_at"], [
            (4204, tenant, 3501, "PART-SPU-SPARK", "火花塞", "IGNITION", False, "个", None, "ACTIVE", T(1, 6), T(1, 6)),
            (4205, tenant, 3501, "PART-SPU-WIPER", "雨刮片", "WIPER", True, "支", None, "ACTIVE", T(1, 6), T(1, 6)),
            (4206, tenant, 3501, "PART-SPU-FLUID", "刹车油", "FLUID", False, "瓶", None, "ACTIVE", T(1, 6), T(1, 6)),
        ])
        o.ins("mst_part_sku", ["id", "tenant_id", "spu_id", "sku_code", "sku_name", "oem_part_no", "pack_spec", "retail_price_cents", "min_retail_price_cents", "max_retail_price_cents", "ref_cost_cents", "approval_status", "status", "created_at", "updated_at"], [
            (4311, tenant, 4201, "PART-OIL-FILTER-PREMIUM", "长效机油滤清器", "OEM-OIL-PRE-001", "1个/盒", 9500, 7500, 11000, 5200, "APPROVED", "ACTIVE", T(1, 6), T(1, 6)),
            (4312, tenant, 4201, "PART-OIL-FILTER-ECONOMY", "经济型机油滤清器", "OEM-OIL-ECO-001", "1个/盒", 6000, 4500, 7000, 3200, "APPROVED", "STOP_PURCHASE", T(1, 6), T(1, 6)),
            (4313, tenant, 4202, "PART-BRAKE-FRONT-CERAMIC", "陶瓷前刹车片", "OEM-BRAKE-CER-001", "1套", 42000, 36000, 46000, 17000, "APPROVED", "ACTIVE", T(1, 6), T(1, 6)),
            (4314, tenant, 4202, "PART-BRAKE-FRONT-SPORT", "运动型前刹车片", "OEM-BRAKE-SPT-001", "1套", 48000, 42000, 52000, 20000, "PENDING_APPROVAL", "ACTIVE", T(1, 6), T(1, 6)),
            (4315, tenant, 4203, "PART-AIR-FILTER-ACTIVE", "活性炭空调滤芯", "OEM-AIR-ACT-001", "1个/盒", 12000, 9500, 14000, 5500, "APPROVED", "ACTIVE", T(1, 6), T(1, 6)),
            (4316, tenant, 4203, "PART-AIR-FILTER-HEPA", "HEPA 空调滤芯", "OEM-AIR-HEPA-001", "1个/盒", 16000, 13000, 18000, 7200, "DRAFT", "ACTIVE", T(1, 6), T(1, 6)),
            (4317, tenant, 4204, "PART-SPARK-IRIDIUM", "原厂铱金火花塞", "OEM-SPARK-IRI-001", "1只", 8500, 6800, 9500, 3600, "APPROVED", "ACTIVE", T(1, 6), T(1, 6)),
            (4318, tenant, 4204, "PART-SPARK-ECONOMY", "经济型火花塞", "OEM-SPARK-ECO-001", "1只", 4500, 3500, 5500, 1900, "APPROVED", "STOP_PURCHASE", T(1, 6), T(1, 6)),
            (4319, tenant, 4204, "PART-SPARK-PERF", "高性能火花塞", "OEM-SPARK-PRF-001", "1只", 12000, 9800, 13500, 5200, "PENDING_APPROVAL", "ACTIVE", T(1, 6), T(1, 6)),
            (4320, tenant, 4205, "PART-WIPER-FRONT-24", "前雨刮片 24 寸", "OEM-WIPER-F24", "1支", 9500, 7500, 11000, 4200, "APPROVED", "ACTIVE", T(1, 6), T(1, 6)),
            (4321, tenant, 4205, "PART-WIPER-REAR-16", "后雨刮片 16 寸", "OEM-WIPER-R16", "1支", 6500, 5000, 7500, 2800, "APPROVED", "INACTIVE", T(1, 6), T(1, 6)),
            (4322, tenant, 4205, "PART-WIPER-SET-FRAMELESS", "无骨雨刮套装", "OEM-WIPER-SET", "1套", 18000, 14500, 20000, 8200, "DRAFT", "ACTIVE", T(1, 6), T(1, 6)),
            (4323, tenant, 4206, "PART-FLUID-BRAKE-DOT4", "DOT4 刹车油 1L", "OEM-FLUID-DOT4", "1瓶", 5500, 4200, 6500, 2400, "APPROVED", "ACTIVE", T(1, 6), T(1, 6)),
            (4324, tenant, 4206, "PART-FLUID-BRAKE-DOT51", "DOT5.1 刹车油 1L", "OEM-FLUID-DOT51", "1瓶", 7500, 5800, 8500, 3400, "APPROVED", "STOP_PURCHASE", T(1, 6), T(1, 6)),
            (4325, tenant, 4206, "PART-FLUID-BRAKE-CLEANER", "制动液清洗剂", "OEM-FLUID-CLN", "1瓶", 3800, 2800, 4500, 1500, "DRAFT", "INACTIVE", T(1, 6), T(1, 6)),
        ])
        o.ins("mst_supplier", ["id", "tenant_id", "supplier_code", "supplier_name", "status", "created_at", "updated_at"], [
            (6211, tenant, "SUP-NEWENERGY-A", "华东新能源配件中心", "ACTIVE", T(1, 6), T(1, 6)),
            (6212, tenant, "SUP-LYNKCO-OEM", "领克原厂备件中心", "ACTIVE", T(1, 6), T(1, 6)),
            (6213, tenant, "SUP-OLD-REGION", "停用区域供应商", "INACTIVE", T(1, 6), T(1, 6)),
        ])
        o.ins("mst_customer", ["id", "tenant_id", "customer_no", "customer_name", "mobile", "id_card_no", "created_at", "updated_at", "customer_type", "birthday", "source_store_id", "do_not_disturb"], [
            (6011, tenant, "CUS-A-011", "钱先生", "13900003001", "330102198501013301", T(1, 10), T(1, 10), "INDIVIDUAL", D(1, 12), 1101, False),
            (6012, tenant, "CUS-A-012", "李女士", "13900003002", "330102199003023302", T(2, 10), T(2, 10), "INDIVIDUAL", D(2, 18), 1102, False),
            (6013, tenant, "CUS-A-013", "王先生", "13900003003", "330102198807033303", T(3, 10), T(3, 10), "INDIVIDUAL", D(3, 9), 1101, False),
            (6014, tenant, "CUS-A-014", "赵女士", "13900003004", "330102199206043304", T(4, 10), T(4, 10), "INDIVIDUAL", D(4, 21), 1103, False),
            (6015, tenant, "CUS-A-015", "陈先生", "13900003005", "330102198409053305", T(5, 10), T(5, 10), "INDIVIDUAL", D(5, 15), 1101, True),
            (6016, tenant, "CUS-A-016", "刘女士", "13900003006", "330102199107063306", T(6, 10), T(6, 10), "INDIVIDUAL", D(6, 25), 1102, False),
            (6017, tenant, "CUS-A-017", "孙女士", "13900003007", "330102198912073307", T(7, 10), T(7, 10), "INDIVIDUAL", D(7, 3), 1103, False),
        ])
        o.ins("mst_customer_vehicle", ["id", "tenant_id", "vin", "customer_id", "vehicle_sku_id", "brand_name", "model_name", "source_type", "sold_store_id", "sold_order_id", "delivered_at", "created_at", "last_service_store_id", "last_service_at", "last_service_mileage_km", "updated_at"], [
            (6601, tenant, "VIN-DEMO-CV-001", 6001, 4001, "领克", "领克 03 2026 2.0TD 劲Pro", "SELF_SOLD", 1101, 7913, T(5, 15, 10), T(5, 15, 10), 1101, T(11, 20, 10), 8500, T(11, 20, 10)),
            (6602, tenant, "VIN-DEMO-CV-002", 6002, 4001, "领克", "领克 03 2026 2.0TD 劲Pro", "SELF_SOLD", 1101, 7911, T(6, 1, 10), T(6, 1, 10), 1102, T(10, 12, 10), 4300, T(10, 12, 10)),
            (6603, tenant, "VIN-DEMO-CV-003", 6003, 4001, "领克", "领克 03 2026 2.0TD 劲Pro", "SELF_SOLD", 1101, 7912, T(4, 10, 10), T(4, 10, 10), 1101, T(9, 18, 10), 6900, T(9, 18, 10)),
            (6604, tenant, "VIN-DEMO-CV-004", 6011, 4021, "领克", "领克 03 2025 1.5TD 劲Pro", "SELF_SOLD", 1101, None, T(2, 20, 10), T(2, 20, 10), 1101, T(8, 8, 10), 5200, T(8, 8, 10)),
            (6605, tenant, "VIN-DEMO-CV-005", 6012, 4023, "极氪", "极氪 001 2026 YOU 版", "SELF_SOLD", 1102, None, T(3, 12, 10), T(3, 12, 10), 1102, T(10, 5, 10), 3100, T(10, 5, 10)),
            (6606, tenant, "VIN-DEMO-CV-006", 6013, 4025, "吉利", "吉利 星越L 2026 2.0T 四驱旗舰型", "SELF_SOLD", 1101, None, T(4, 18, 10), T(4, 18, 10), 1101, T(11, 2, 10), 7600, T(11, 2, 10)),
            (6607, tenant, "VIN-DEMO-CV-007", 6014, 4031, "奥迪", "奥迪 A4L 2026 40 TFSI 豪华动感型", "SELF_SOLD", 1103, None, T(6, 22, 10), T(6, 22, 10), 1103, T(12, 3, 10), 2800, T(12, 3, 10)),
            (6608, tenant, "VIN-DEMO-CV-008", 6016, 4034, "沃尔沃", "沃尔沃 XC60 2026 B5 智逸豪华版", "SELF_SOLD", 1102, None, T(7, 8, 10), T(7, 8, 10), 1102, T(12, 6, 10), 1900, T(12, 6, 10)),
            (6609, tenant, "VIN-DEMO-CV-009", 6017, 4037, "凯迪拉克", "凯迪拉克 锐歌 2026 后驱长续航版", "SELF_SOLD", 1103, None, T(8, 16, 10), T(8, 16, 10), 1103, T(12, 10, 10), 1200, T(12, 10, 10)),
            (6610, tenant, "VIN-DEMO-CV-010", 6015, 4002, "极氪", "极氪 001 2026 WE 版", "EXTERNAL", 1101, None, T(1, 15, 10), T(1, 15, 10), 1101, T(7, 15, 10), 12000, T(7, 15, 10)),
            (6611, tenant, "VIN-DEMO-CV-011", 6002, 4004, "宝马", "宝马 325Li 2026 M 运动套装", "EXTERNAL", 1102, None, T(2, 10, 10), T(2, 10, 10), 1102, T(9, 9, 10), 15000, T(9, 9, 10)),
            (6612, tenant, "VIN-DEMO-CV-012", 6003, 4005, "奔驰", "奔驰 C 260 L 2026 运动版", "EXTERNAL", 1103, None, T(3, 5, 10), T(3, 5, 10), 1103, T(8, 20, 10), 9800, T(8, 20, 10)),
        ])
        o.ins("sys_store_brand", ["id", "tenant_id", "store_id", "brand_id", "status", "created_at", "updated_at"], [
            (3711, tenant, 1101, 3506, "ACTIVE", T(1, 6), T(1, 6)),
            (3712, tenant, 1101, 3507, "ACTIVE", T(1, 6), T(1, 6)),
            (3713, tenant, 1101, 3508, "ACTIVE", T(1, 6), T(1, 6)),
            (3714, tenant, 1102, 3506, "ACTIVE", T(1, 6), T(1, 6)),
            (3715, tenant, 1102, 3507, "ACTIVE", T(1, 6), T(1, 6)),
            (3716, tenant, 1103, 3508, "ACTIVE", T(1, 6), T(1, 6)),
        ])
        o.ins("mst_store_sku_price", ["id", "tenant_id", "store_id", "sku_type", "sku_id", "store_retail_price_cents", "status", "updated_by", "created_at", "updated_at"], [
            (8811, tenant, 1101, "VEHICLE_SKU", 4021, 14800000, "ACTIVE", 3001, T(1, 6), T(1, 6)),
            (8812, tenant, 1101, "VEHICLE_SKU", 4027, 36500000, "ACTIVE", 3001, T(1, 6), T(1, 6)),
            (8813, tenant, 1102, "VEHICLE_SKU", 4031, 34500000, "ACTIVE", 3001, T(1, 6), T(1, 6)),
            (8814, tenant, 1103, "VEHICLE_SKU", 4037, 43500000, "ACTIVE", 3001, T(1, 6), T(1, 6)),
            (8815, tenant, 1101, "PART_SKU", 4311, 9200, "ACTIVE", 3001, T(1, 6), T(1, 6)),
            (8816, tenant, 1101, "PART_SKU", 4317, 8200, "INACTIVE", 3001, T(1, 6), T(1, 6)),
        ])
        o.ins("mst_warehouse", ["id", "tenant_id", "store_id", "warehouse_code", "warehouse_name", "warehouse_type", "address", "status", "created_at", "updated_at"], [
            (5504, tenant, 1103, "WH-A3-QUICK", "A3 快修配件仓", "PART", "A3 城西店快修配件仓", "ACTIVE", T(1, 6), T(1, 6)),
            (5505, tenant, 1102, "WH-A2-QUICK", "A2 快修配件仓", "PART", "A2 城东店快修配件仓", "ACTIVE", T(1, 6), T(1, 6)),
            (5506, tenant, 1101, "WH-A1-BOUTIQUE", "A1 精品快修仓", "PART", "A1 旗舰店精品快修配件仓", "ACTIVE", T(1, 6), T(1, 6)),
        ])
        o.ins("apr_rule", ["id", "tenant_id", "store_id", "biz_type", "rule_name", "condition_json", "steps_json", "priority", "status", "created_at", "updated_at"], [
            (8021, tenant, 0, "SALES_DISCOUNT", "销售折扣审批（已停用）", None, '[{"step":1,"role":"STORE_GM"}]', 9, "INACTIVE", T(1, 6), T(1, 6)),
            (8022, tenant, 0, "SKU_CATALOG_CHANGE", "SKU 目录变更审批（已停用）", None, '[{"step":1,"role":"GROUP_ADMIN"}]', 9, "INACTIVE", T(1, 6), T(1, 6)),
            (8023, tenant, 0, "STOCK_ADJUST", "库存调整审批（已停用）", None, '[{"step":1,"role":"AFTERSALES_MANAGER"}]', 9, "INACTIVE", T(1, 6), T(1, 6)),
        ])

    if tenant == 1002:
        o.ins("sys_store", ["id", "tenant_id", "store_code", "store_name", "status", "created_at", "updated_at"], [
            (1202, tenant, "B2", "B2 滨海店", "OPEN", T(1, 5), T(1, 5)),
        ])
        o.ins("sys_role", ["id", "tenant_id", "role_code", "role_name", "data_scope", "created_at", "updated_at"], [
            (2101, tenant, "GROUP_ADMIN", "集团管理员", "ALL_TENANT", T(1, 5), T(1, 5)),
            (2102, tenant, "STORE_FINANCE", "门店财务", "STORE", T(1, 5), T(1, 5)),
            (2103, tenant, "STORE_GM", "门店总经理", "STORE", T(1, 5), T(1, 5)),
            (2104, tenant, "GROUP_FINANCE", "集团财务主管", "ALL_TENANT", T(1, 5), T(1, 5)),
            (2105, tenant, "SERVICE_ADVISOR", "服务顾问", "STORE", T(1, 5), T(1, 5)),
            (2106, tenant, "TECHNICIAN", "维修技师", "STORE", T(1, 5), T(1, 5)),
            (2107, tenant, "QC_INSPECTOR", "质检员", "STORE", T(1, 5), T(1, 5)),
            (2108, tenant, "WAREHOUSE_KEEPER", "配件库管", "STORE", T(1, 5), T(1, 5)),
            (2109, tenant, "AFTERSALES_MANAGER", "售后经理", "STORE", T(1, 5), T(1, 5)),
            (2110, tenant, "SALES_MANAGER", "展厅经理", "STORE", T(1, 5), T(1, 5)),
            (2111, tenant, "HR_ADMIN", "集团人事主管", "ALL_TENANT", T(1, 5), T(1, 5)),
            (2112, tenant, "STORE_HR", "门店人事专员", "STORE", T(1, 5), T(1, 5)),
        ])
        o.ins("sys_permission", ["id", "tenant_id", "perm_code", "perm_name", "created_at", "updated_at"], [
            (2951, tenant, "analytics:operating:view", "查看经营分析", T(1, 5), T(1, 5)),
            (2952, tenant, "analytics:finance:view", "查看财务分析", T(1, 5), T(1, 5)),
            (2953, tenant, "finance:refund:manage", "管理退款单", T(1, 5), T(1, 5)),
            (2954, tenant, "crm:lead:manage", "管理线索", T(1, 5), T(1, 5)),
            (2955, tenant, "hr:department:view", "查看部门", T(1, 5), T(1, 5)),
            (2956, tenant, "hr:employee:view", "查看员工档案", T(1, 5), T(1, 5)),
            (2957, tenant, "hr:attendance:view", "查看考勤", T(1, 5), T(1, 5)),
            (2958, tenant, "hr:performance:view", "查看绩效", T(1, 5), T(1, 5)),
            (2960, tenant, "hr:sync:view", "查看同步配置与日志", T(1, 5), T(1, 5)),
        ])
        o.ins("sys_user", ["id", "tenant_id", "username", "password_hash", "real_name", "primary_store_id", "status", "created_at", "updated_at"], [
            (3101, tenant, "admin-b1", PW, "钱集团", 1201, "ACTIVE", T(1, 5), T(1, 5)),
            (3102, tenant, "cashier-b1", PW, "孙出纳", 1201, "ACTIVE", T(1, 5), T(1, 5)),
            (3103, tenant, "gm-b1", PW, "周店总", 1201, "ACTIVE", T(1, 5), T(1, 5)),
            (3104, tenant, "gfinance-b", PW, "吴财务", 1201, "ACTIVE", T(1, 5), T(1, 5)),
            (3105, tenant, "sa-b1", PW, "郑顾问", 1201, "ACTIVE", T(1, 5), T(1, 5)),
            (3106, tenant, "tech-b1", PW, "冯技师", 1201, "ACTIVE", T(1, 5), T(1, 5)),
            (3107, tenant, "qc-b1", PW, "陈质检", 1201, "ACTIVE", T(1, 5), T(1, 5)),
            (3108, tenant, "parts-b1", PW, "褚库管", 1201, "ACTIVE", T(1, 5), T(1, 5)),
            (3109, tenant, "aftmgr-b1", PW, "卫经理", 1201, "ACTIVE", T(1, 5), T(1, 5)),
            (3110, tenant, "salesmgr-b1", PW, "蒋经理", 1201, "ACTIVE", T(1, 5), T(1, 5)),
            (3111, tenant, "hradmin-b", PW, "沈人事", 1201, "ACTIVE", T(1, 5), T(1, 5)),
            (3112, tenant, "storehr-b1", PW, "韩人事", 1201, "ACTIVE", T(1, 5), T(1, 5)),
            (3113, tenant, "parts-b2", PW, "杨库管", 1202, "ACTIVE", T(1, 5), T(1, 5)),
        ])
        o.ins("sys_user_role", ["id", "tenant_id", "user_id", "role_id", "scope_store_id", "created_at", "updated_at"], [
            (3301, tenant, 3101, 2101, 0, T(1, 5), T(1, 5)),
            (3302, tenant, 3102, 2102, 1201, T(1, 5), T(1, 5)),
            (3303, tenant, 3103, 2103, 1201, T(1, 5), T(1, 5)),
            (3304, tenant, 3103, 2103, 1202, T(1, 5), T(1, 5)),
            (3305, tenant, 3104, 2104, 0, T(1, 5), T(1, 5)),
            (3306, tenant, 3105, 2105, 1201, T(1, 5), T(1, 5)),
            (3307, tenant, 3106, 2106, 1201, T(1, 5), T(1, 5)),
            (3308, tenant, 3107, 2107, 1201, T(1, 5), T(1, 5)),
            (3309, tenant, 3108, 2108, 1201, T(1, 5), T(1, 5)),
            (3310, tenant, 3109, 2109, 1201, T(1, 5), T(1, 5)),
            (3311, tenant, 3110, 2110, 1201, T(1, 5), T(1, 5)),
            (3312, tenant, 3111, 2111, 0, T(1, 5), T(1, 5)),
            (3313, tenant, 3112, 2112, 1201, T(1, 5), T(1, 5)),
            (3314, tenant, 3113, 2108, 1202, T(1, 5), T(1, 5)),
        ])
        o.ins("mst_brand", ["id", "tenant_id", "brand_code", "brand_name", "brand_scope", "logo_url", "sort_order", "status", "created_at", "updated_at"], [
            (3512, tenant, "GEELY", "吉利", "VEHICLE", None, 2, "ACTIVE", T(1, 5), T(1, 5)),
            (3513, tenant, "BMW", "宝马", "VEHICLE", None, 3, "ACTIVE", T(1, 5), T(1, 5)),
        ])
        o.ins("mst_vehicle_spu", ["id", "tenant_id", "brand_id", "spu_code", "spu_name", "body_type", "segment", "status", "created_at", "updated_at"], [
            (3612, tenant, 3511, "SPU-B-LYNKCO-03", "领克 03", "SEDAN", "B", "ACTIVE", T(1, 5), T(1, 5)),
            (3613, tenant, 3512, "SPU-B-GEELY-XINGYUE", "吉利 星越L", "SUV", "C", "ACTIVE", T(1, 5), T(1, 5)),
            (3614, tenant, 3513, "SPU-B-BMW-3", "宝马 3 系", "SEDAN", "B", "ACTIVE", T(1, 5), T(1, 5)),
        ])
        o.ins("mst_vehicle_sku", ["id", "tenant_id", "spu_id", "sku_code", "sku_name", "model_year", "fuel_type", "trim_name", "spec_json", "msrp_cents", "min_retail_price_cents", "max_retail_price_cents", "approval_status", "status", "created_at", "updated_at"], [
            (4051, tenant, 3611, "LYNKCO-08-2025", "领克 08 2025 EM-P 标准续航", 2025, "PHEV", "标准续航", None, 21000000, 19500000, 21000000, "APPROVED", "INACTIVE", T(1, 6), T(1, 6)),
            (4052, tenant, 3612, "B-LYNKCO-03-2026", "领克 03 2026 2.0TD 劲Pro", 2026, "ICE", "劲Pro", None, 16000000, 14500000, 16000000, "APPROVED", "ACTIVE", T(1, 6), T(1, 6)),
            (4053, tenant, 3612, "B-LYNKCO-03-2025", "领克 03 2025 1.5TD 劲Pro", 2025, "ICE", "劲Pro", None, 15000000, 13500000, 15000000, "APPROVED", "ACTIVE", T(1, 6), T(1, 6)),
            (4054, tenant, 3613, "B-GEELY-XINGYUE-2026", "吉利 星越L 2026 2.0T 豪华型", 2026, "ICE", "豪华型", None, 16000000, 14500000, 16000000, "APPROVED", "ACTIVE", T(1, 6), T(1, 6)),
            (4055, tenant, 3613, "B-GEELY-XINGYUE-2026-4WD", "吉利 星越L 2026 2.0T 四驱旗舰型", 2026, "ICE", "四驱旗舰型", None, 17500000, 15800000, 17500000, "PENDING_APPROVAL", "ACTIVE", T(1, 6), T(1, 6)),
            (4056, tenant, 3614, "B-BMW-325LI-2026", "宝马 325Li 2026 M 运动套装", 2026, "ICE", "M 运动套装", None, 34000000, 29000000, 34000000, "APPROVED", "ACTIVE", T(1, 6), T(1, 6)),
            (4057, tenant, 3614, "B-BMW-330LI-2026", "宝马 330Li 2026 M 运动曜夜套装", 2026, "ICE", "M 运动曜夜", None, 37000000, 32000000, 37000000, "APPROVED", "STOP_PURCHASE", T(1, 6), T(1, 6)),
        ])
        o.ins("mst_part_spu", ["id", "tenant_id", "brand_id", "spu_code", "spu_name", "category_code", "is_accessory", "unit", "common_spec_json", "status", "created_at", "updated_at"], [
            (4251, tenant, 3511, "B-PART-SPU-FILTER", "机油滤清器", "FILTER", False, "个", None, "ACTIVE", T(1, 6), T(1, 6)),
            (4252, tenant, 3511, "B-PART-SPU-BRAKE", "前刹车片", "BRAKE", False, "套", None, "ACTIVE", T(1, 6), T(1, 6)),
            (4253, tenant, 3511, "B-PART-SPU-AIR", "空调滤芯", "FILTER", False, "个", None, "ACTIVE", T(1, 6), T(1, 6)),
        ])
        o.ins("mst_part_sku", ["id", "tenant_id", "spu_id", "sku_code", "sku_name", "oem_part_no", "pack_spec", "retail_price_cents", "min_retail_price_cents", "max_retail_price_cents", "ref_cost_cents", "approval_status", "status", "created_at", "updated_at"], [
            (4351, tenant, 4251, "B-PART-OIL-FILTER", "原厂机油滤清器", "OEM-B-OIL-001", "1个/盒", 8000, 6000, 9000, 4500, "APPROVED", "ACTIVE", T(1, 6), T(1, 6)),
            (4352, tenant, 4251, "B-PART-OIL-FILTER-PREMIUM", "长效机油滤清器", "OEM-B-OIL-002", "1个/盒", 9500, 7500, 11000, 5200, "APPROVED", "ACTIVE", T(1, 6), T(1, 6)),
            (4353, tenant, 4252, "B-PART-BRAKE-FRONT", "原厂前刹车片", "OEM-B-BRAKE-001", "1套", 30000, 26000, 32000, 12500, "APPROVED", "ACTIVE", T(1, 6), T(1, 6)),
            (4354, tenant, 4253, "B-PART-AIR-FILTER", "原厂空调滤芯", "OEM-B-AIR-001", "1个/盒", 9000, 7000, 10000, 4500, "APPROVED", "ACTIVE", T(1, 6), T(1, 6)),
            (4355, tenant, 4253, "B-PART-AIR-FILTER-ACTIVE", "活性炭空调滤芯", "OEM-B-AIR-002", "1个/盒", 12000, 9500, 14000, 5500, "PENDING_APPROVAL", "INACTIVE", T(1, 6), T(1, 6)),
        ])
        o.ins("mst_supplier", ["id", "tenant_id", "supplier_code", "supplier_name", "status", "created_at", "updated_at"], [
            (6251, tenant, "SUP-B-OEM", "华北原厂配件供应中心", "ACTIVE", T(1, 6), T(1, 6)),
            (6252, tenant, "SUP-B-OLD", "停用供应商", "INACTIVE", T(1, 6), T(1, 6)),
        ])
        o.ins("mst_customer", ["id", "tenant_id", "customer_no", "customer_name", "mobile", "id_card_no", "created_at", "updated_at", "customer_type", "birthday", "source_store_id", "do_not_disturb"], [
            (6151, tenant, "CUS-B-011", "冯先生", "13900004001", "110102198502014401", T(1, 10), T(1, 10), "INDIVIDUAL", D(1, 20), 1201, False),
            (6152, tenant, "CUS-B-012", "陈女士", "13900004002", "110102199103024402", T(2, 10), T(2, 10), "INDIVIDUAL", D(2, 14), 1202, False),
            (6153, tenant, "CUS-B-013", "褚先生", "13900004003", "110102198706034403", T(3, 10), T(3, 10), "INDIVIDUAL", D(3, 8), 1201, False),
            (6154, tenant, "CUS-B-014", "卫女士", "13900004004", "110102199209044404", T(4, 10), T(4, 10), "INDIVIDUAL", D(4, 27), 1201, False),
            (6155, tenant, "CUS-B-015", "蒋先生", "13900004005", "110102198311054405", T(5, 10), T(5, 10), "INDIVIDUAL", D(5, 19), 1202, True),
            (6156, tenant, "CUS-B-016", "沈女士", "13900004006", "110102199406064406", T(6, 10), T(6, 10), "INDIVIDUAL", D(6, 6), 1201, False),
            (6157, tenant, "CUS-B-017", "韩先生", "13900004007", "110102198810074407", T(7, 10), T(7, 10), "INDIVIDUAL", D(7, 16), 1202, False),
            (6158, tenant, "CUS-B-018", "杨女士", "13900004008", "110102199112084408", T(8, 10), T(8, 10), "INDIVIDUAL", D(8, 22), 1201, False),
            (6159, tenant, "CUS-B-019", "朱先生", "13900004009", "110102198704094409", T(9, 10), T(9, 10), "INDIVIDUAL", D(9, 11), 1202, False),
        ])
        o.ins("mst_customer_vehicle", ["id", "tenant_id", "vin", "customer_id", "vehicle_sku_id", "brand_name", "model_name", "source_type", "sold_store_id", "sold_order_id", "delivered_at", "created_at", "last_service_store_id", "last_service_at", "last_service_mileage_km", "updated_at"], [
            (6701, tenant, "VIN-B1-CV-001", 6151, 4052, "领克", "领克 03 2026 2.0TD 劲Pro", "SELF_SOLD", 1201, None, T(2, 18, 10), T(2, 18, 10), 1201, T(9, 12, 10), 6400, T(9, 12, 10)),
            (6702, tenant, "VIN-B1-CV-002", 6152, 4054, "吉利", "吉利 星越L 2026 2.0T 豪华型", "SELF_SOLD", 1202, None, T(3, 22, 10), T(3, 22, 10), 1202, T(10, 8, 10), 5200, T(10, 8, 10)),
            (6703, tenant, "VIN-B1-CV-003", 6153, 4056, "宝马", "宝马 325Li 2026 M 运动套装", "SELF_SOLD", 1201, None, T(4, 15, 10), T(4, 15, 10), 1201, T(11, 3, 10), 8100, T(11, 3, 10)),
            (6704, tenant, "VIN-B1-CV-004", 6154, 4053, "领克", "领克 03 2025 1.5TD 劲Pro", "SELF_SOLD", 1201, None, T(5, 20, 10), T(5, 20, 10), 1201, T(11, 20, 10), 4300, T(11, 20, 10)),
            (6705, tenant, "VIN-B1-CV-005", 6156, 4057, "宝马", "宝马 330Li 2026 M 运动曜夜套装", "SELF_SOLD", 1201, None, T(6, 12, 10), T(6, 12, 10), 1202, T(12, 2, 10), 2900, T(12, 2, 10)),
            (6706, tenant, "VIN-B1-CV-006", 6157, 4052, "领克", "领克 03 2026 2.0TD 劲Pro", "SELF_SOLD", 1202, None, T(7, 18, 10), T(7, 18, 10), 1202, T(12, 5, 10), 1800, T(12, 5, 10)),
            (6707, tenant, "VIN-B1-CV-007", 6158, 4054, "吉利", "吉利 星越L 2026 2.0T 豪华型", "SELF_SOLD", 1201, None, T(8, 9, 10), T(8, 9, 10), 1201, T(12, 8, 10), 900, T(12, 8, 10)),
            (6708, tenant, "VIN-B1-CV-008", 6159, 4056, "宝马", "宝马 325Li 2026 M 运动套装", "SELF_SOLD", 1202, None, T(9, 14, 10), T(9, 14, 10), 1202, T(12, 11, 10), 600, T(12, 11, 10)),
            (6709, tenant, "VIN-B1-CV-009", 6101, 4011, "领克", "领克 08 2026 EM-P 长续航", "SELF_SOLD", 1201, None, T(1, 20, 10), T(1, 20, 10), 1201, T(8, 8, 10), 11000, T(8, 8, 10)),
            (6710, tenant, "VIN-B1-CV-010", 6155, 4052, "领克", "领克 03 2026 2.0TD 劲Pro", "EXTERNAL", 1201, None, T(2, 5, 10), T(2, 5, 10), 1201, T(7, 7, 10), 14000, T(7, 7, 10)),
            (6711, tenant, "VIN-B1-CV-011", 6151, 4056, "宝马", "宝马 325Li 2026 M 运动套装", "EXTERNAL", 1202, None, T(3, 8, 10), T(3, 8, 10), 1202, T(9, 9, 10), 12500, T(9, 9, 10)),
            (6712, tenant, "VIN-B1-CV-012", 6153, 4054, "吉利", "吉利 星越L 2026 2.0T 豪华型", "EXTERNAL", 1201, None, T(4, 2, 10), T(4, 2, 10), 1201, T(10, 10, 10), 9800, T(10, 10, 10)),
        ])
        o.ins("sys_store_brand", ["id", "tenant_id", "store_id", "brand_id", "status", "created_at", "updated_at"], [
            (3752, tenant, 1201, 3512, "ACTIVE", T(1, 6), T(1, 6)),
            (3753, tenant, 1201, 3513, "ACTIVE", T(1, 6), T(1, 6)),
            (3754, tenant, 1202, 3511, "ACTIVE", T(1, 6), T(1, 6)),
            (3755, tenant, 1202, 3512, "ACTIVE", T(1, 6), T(1, 6)),
            (3756, tenant, 1202, 3513, "ACTIVE", T(1, 6), T(1, 6)),
        ])
        o.ins("mst_store_sku_price", ["id", "tenant_id", "store_id", "sku_type", "sku_id", "store_retail_price_cents", "status", "updated_by", "created_at", "updated_at"], [
            (8851, tenant, 1201, "VEHICLE_SKU", 4052, 15800000, "ACTIVE", 3101, T(1, 6), T(1, 6)),
            (8852, tenant, 1202, "VEHICLE_SKU", 4056, 33500000, "ACTIVE", 3101, T(1, 6), T(1, 6)),
            (8853, tenant, 1201, "PART_SKU", 4351, 7800, "ACTIVE", 3101, T(1, 6), T(1, 6)),
            (8854, tenant, 1202, "PART_SKU", 4353, 29500, "ACTIVE", 3101, T(1, 6), T(1, 6)),
        ])
        o.ins("mst_warehouse", ["id", "tenant_id", "store_id", "warehouse_code", "warehouse_name", "warehouse_type", "address", "status", "created_at", "updated_at"], [
            (5551, tenant, 1201, "WH-B1-PART", "B1 配件仓", "PART", "B1 北方店售后配件仓", "ACTIVE", T(1, 6), T(1, 6)),
            (5552, tenant, 1201, "WH-B1-QUICK", "B1 快修仓", "PART", "B1 北方店快修配件仓", "ACTIVE", T(1, 6), T(1, 6)),
            (5553, tenant, 1202, "WH-B2-PART", "B2 配件仓", "PART", "B2 滨海店售后配件仓", "ACTIVE", T(1, 6), T(1, 6)),
            (5554, tenant, 1202, "WH-B2-QUICK", "B2 快修仓", "PART", "B2 滨海店快修配件仓", "ACTIVE", T(1, 6), T(1, 6)),
        ])
        o.ins("apr_rule", ["id", "tenant_id", "store_id", "biz_type", "rule_name", "condition_json", "steps_json", "priority", "status", "created_at", "updated_at"], [
            (8201, tenant, 0, "SPECIAL_DELIVERY", "交车特批（店长 + 财务）", None, '[{"step":1,"role":"STORE_GM"},{"step":2,"role":"STORE_FINANCE"}]', 1, "ACTIVE", T(1, 6), T(1, 6)),
            (8202, tenant, 0, "AFTER_DISCOUNT", "售后折让审批（售后经理）", None, '[{"step":1,"role":"AFTERSALES_MANAGER"}]', 1, "ACTIVE", T(1, 6), T(1, 6)),
            (8203, tenant, 0, "PERIOD_REOPEN", "反关账审批（集团财务主管）", None, '[{"step":1,"role":"GROUP_FINANCE"}]', 1, "ACTIVE", T(1, 6), T(1, 6)),
            (8204, tenant, 0, "AFTER_TRANSFER", "跨店调拨审批（售后经理）", None, '[{"step":1,"role":"AFTERSALES_MANAGER"}]', 1, "ACTIVE", T(1, 6), T(1, 6)),
            (8205, tenant, 0, "AFTER_STOCKTAKE", "配件盘点审批（售后经理）", None, '[{"step":1,"role":"AFTERSALES_MANAGER"}]', 1, "ACTIVE", T(1, 6), T(1, 6)),
            (8206, tenant, 0, "AFTER_REVERSAL", "反结算审批（售后经理 + 门店财务）", None, '[{"step":1,"role":"AFTERSALES_MANAGER"},{"step":2,"role":"STORE_FINANCE"}]', 1, "ACTIVE", T(1, 6), T(1, 6)),
            (8207, tenant, 0, "PART_PURCHASE", "配件采购审批（低额：售后经理）", '{"amount_cents":{"lt":5000000}}', '[{"step":1,"role":"AFTERSALES_MANAGER"}]', 1, "ACTIVE", T(1, 6), T(1, 6)),
            (8208, tenant, 0, "PART_PURCHASE", "配件采购审批（高额：售后经理 + 集团财务）", '{"amount_cents":{"gte":5000000}}', '[{"step":1,"role":"AFTERSALES_MANAGER"},{"step":2,"role":"GROUP_FINANCE"}]', 2, "ACTIVE", T(1, 6), T(1, 6)),
            (8209, tenant, 0, "VEH_PURCHASE", "整车采购审批（店长 + 集团财务）", None, '[{"step":1,"role":"STORE_GM"},{"step":2,"role":"GROUP_FINANCE"}]', 1, "ACTIVE", T(1, 6), T(1, 6)),
            (8210, tenant, 0, "SALES_REFUND", "新车退订审批（店长 + 门店财务）", None, '[{"step":1,"role":"STORE_GM"},{"step":2,"role":"STORE_FINANCE"}]', 1, "ACTIVE", T(1, 6), T(1, 6)),
            (8211, tenant, 0, "HR_PERFORMANCE", "绩效定档审批（门店总经理）", None, '[{"step":1,"role":"STORE_GM"}]', 1, "ACTIVE", T(1, 6), T(1, 6)),
            (8212, tenant, 0, "SALES_DISCOUNT", "销售折扣审批（已停用）", None, '[{"step":1,"role":"STORE_GM"}]', 9, "INACTIVE", T(1, 6), T(1, 6)),
        ])




class IdGen:
    def __init__(self, bases):
        self.cur = dict(bases)

    def take(self, key, n=1):
        base = self.cur[key]
        self.cur[key] = base + n
        return base if n == 1 else list(range(base, base + n))


A_IDS = dict(
    unit=5201, unit_txn=9901, order=8011, order_item=8051, delivery=8021, esign=9011,
    ar=9411, cost=9301, po=41001, po_item=41101, transfer=41201, transfer_item=41301,
    stocktake=41401, stocktake_item=41501, payment_order=61101, payment_txn=61201,
    payable=61001, refund=61301, invoice=61401, recon_batch=61501, recon_diff=61601,
    period=9121, cust_vehicle=6621, aft_reception=7201, wo=7301, labor=7331, wo_part=7411,
    reversal=7801, part_po=51001, part_po_item=51041, part_receipt=51201, part_receipt_item=51301,
    part_return=51401, part_return_item=51451, part_transfer=51501, part_transfer_item=51601,
    part_stocktake=51701, part_stocktake_item=51801, stock_row=5695, batch=6001, stock_txn=6201,
    apr_instance=71001, apr_task=71101, lead=8351, follow_up=8421, campaign=8202, channel=8105,
    care_rule=8506, care_task=8621, appt=8721, touch=84001, processed=84101, outbox=85001,
    sys_audit=31001, plt_audit=31101, support_grant=31201, file=31401, period_lock=31501,
    oauth_grant=31601, ai_session=31701, ai_message=31801, dept=20008, employee=5111,
    attendance=23401, perf_plan=24003, perf_plan_item=24301, perf_review=25201,
    perf_review_item=25301, sync_log=22011,
)

B_IDS = dict(
    unit=5301, unit_txn=10001, order=8111, order_item=8131, delivery=8121, esign=9061,
    ar=9481, cost=9371, po=42001, po_item=42101, transfer=42201, transfer_item=42301,
    stocktake=42401, stocktake_item=42501, payment_order=63101, payment_txn=63201,
    payable=63001, refund=63301, invoice=63401, recon_batch=63501, recon_diff=63601,
    period=9171, cust_vehicle=6751, aft_reception=7251, wo=7351, labor=7361, wo_part=7371,
    reversal=7851, part_po=52001, part_po_item=52051, part_receipt=52101,
    part_receipt_item=52151, part_return=52201, part_return_item=52251, part_transfer=52301,
    part_transfer_item=52351, part_stocktake=52401, part_stocktake_item=52451, stock_row=5741,
    batch=7001, stock_txn=7101, apr_instance=72001, apr_task=72101, lead=8381, follow_up=8461,
    campaign=8251, channel=8151, care_rule=8551, care_task=8651, appt=8751, touch=84201,
    processed=84301, outbox=85201, sys_audit=32001, plt_audit=32101, support_grant=32201,
    file=32401, period_lock=32501, oauth_grant=32601, ai_session=32701, ai_message=32801,
    dept=20101, employee=5211, attendance=23901, perf_plan=24501, perf_plan_item=24601,
    perf_review=25501, perf_review_item=25601, sync_log=22501,
)


A_SKU_MSRP = {
    4001: 16000000, 4002: 26900000, 4003: 16000000, 4004: 34000000, 4005: 36500000,
    4021: 15000000, 4023: 29900000, 4025: 17500000, 4027: 37000000, 4029: 39000000,
    4031: 34800000, 4032: 38500000, 4034: 39900000, 4035: 42900000, 4037: 43900000,
}
B_SKU_MSRP = {
    4011: 22000000, 4052: 16000000, 4053: 15000000, 4054: 16000000, 4056: 34000000,
    4057: 37000000,
}
A_SKU_LIST = list(A_SKU_MSRP.keys())
B_SKU_LIST = list(B_SKU_MSRP.keys())


def gen_vehicle_sales(o, cfg, ids, ledger, plan, sku_msrp, sku_list):
    """Generate vehicle units, purchase orders, transfers, stocktakes, orders,
    deliveries, receivables, payments, invoices, cost items and e-signs."""
    tenant = cfg["tenant"]
    stores = cfg["stores"]
    users = cfg["users"]
    customers = cfg["customers"]
    vprefix = "VIN-A-EXP" if tenant == 1001 else "VIN-B1-EXP"

    # ---- vehicle units (built first so purchase orders can reference them) ------
    unit_rows = []
    unit_by_id = {}
    order_unit_ids = []
    for i in range(plan["unit_count"]):
        uid = ids.take("unit")
        sku = sku_list[i % len(sku_list)]
        msrp = sku_msrp[sku]
        store = stores[i % len(stores)]
        month = (i % 12) + 1
        day = 5 + (i % 18)
        inbound = T(month, day, 9, 30)
        vin = f"{vprefix}-{uid}"
        status = "IN_STOCK"
        damage = "NONE"
        pdi = "PENDING"
        cert = "IN_STORE"
        locked_biz_type = None
        locked_biz_id = None
        if i < plan["order_unit_count"]:
            order_unit_ids.append(uid)
        else:
            j = i - plan["order_unit_count"]
            if j < plan["in_transit_count"]:
                status = "IN_TRANSIT"
                cert = "NOT_ARRIVED"
            elif j < plan["in_transit_count"] + 2:
                status = "TRANSFER_LOCKED"
                locked_biz_type = "TRANSFER"
            elif j < plan["in_transit_count"] + 4:
                status = "IN_STOCK"
                damage = "DAMAGED_LOCKED" if j % 2 == 0 else "REPAIRED"
                pdi = "FAILED" if j % 2 == 0 else "PASSED"
            elif j == plan["in_transit_count"] + 4:
                status = "PDI_PASSED"
                pdi = "PASSED"
                cert = "IN_STORE"
            else:
                status = "IN_STOCK"
                pdi = "PASSED" if j % 2 == 0 else "PENDING"
                cert = "PLEDGED" if j % 3 == 0 else ("REDEEMED" if j % 3 == 1 else "IN_STORE")
        u = dict(id=uid, tenant_id=tenant, store_id=store, vin=vin, vehicle_sku_id=sku,
                 purchase_price_cents=msrp - 1400000, cert_status=cert, status=status,
                 damage_status=damage, pdi_status=pdi, locked_biz_type=locked_biz_type,
                 locked_biz_id=locked_biz_id, inbound_at=inbound, delivered_at=None,
                 version=0, created_at=inbound, updated_at=inbound)
        unit_rows.append(u)
        unit_by_id[uid] = u

    # ---- vehicle purchase orders ------------------------------------------------
    in_transit_vins = [u["vin"] for u in unit_rows[plan["order_unit_count"]: plan["order_unit_count"] + plan["in_transit_count"]]]
    in_stock_vins = [u["vin"] for u in unit_rows[-5:]]
    transit_iter = iter(in_transit_vins)
    stock_iter = iter(in_stock_vins)
    po_rows, po_item_rows = [], []
    po_index = 0
    for status, item_cnt in plan["po_statuses"]:
        po_id = ids.take("po")
        po_index += 1
        month = (po_index % 12) + 1
        day = 3 + (po_index % 20)
        created = T(month, day, 9, 30)
        approved_at = created + dt.timedelta(days=1) if status in ("APPROVED", "PARTIAL_RECEIVED", "COMPLETED") else None
        completed_at = created + dt.timedelta(days=8) if status == "COMPLETED" else None
        cancelled_at = created + dt.timedelta(days=2) if status == "CANCELLED" else None
        store = stores[po_index % len(stores)]
        total = 0
        items = []
        for k in range(item_cnt):
            sku = sku_list[(po_index + k) % len(sku_list)]
            price = sku_msrp[sku] - 1200000
            total += price
            vin = None
            if status == "APPROVED" and k == 0:
                try:
                    vin = next(transit_iter)
                except StopIteration:
                    vin = None
            elif status in ("COMPLETED", "PARTIAL_RECEIVED") and k == 0:
                try:
                    vin = next(stock_iter)
                except StopIteration:
                    vin = None
            if vin is None:
                vin = f"VIN-PO-{tenant}-{po_id}-{k}"
            item_status = {"DRAFT": "DRAFT", "PENDING_APPROVAL": "PENDING", "APPROVED": "PENDING",
                           "PARTIAL_RECEIVED": "RECEIVED" if k == 0 else "PENDING",
                           "COMPLETED": "RECEIVED", "CANCELLED": "CANCELLED"}[status]
            items.append(dict(id=ids.take("po_item"), tenant_id=tenant, store_id=store, po_id=po_id,
                              vehicle_sku_id=sku, vin=vin, unit_price_cents=price, status=item_status,
                              created_at=created, updated_at=created))
        arrival = D(12, 28) if month == 12 else D(month + 1, 15)
        po_rows.append(dict(id=po_id, tenant_id=tenant, store_id=store,
                            po_no=f"VPO-2026-{tenant}-{po_index:03d}",
                            supplier_name="主机厂直供中心", total_amount_cents=total, status=status,
                            approved_at=approved_at, expected_arrival_date=arrival,
                            completed_at=completed_at, cancelled_at=cancelled_at,
                            created_at=created, updated_at=completed_at or cancelled_at or created))
        po_item_rows.extend(items)
    o.ins("veh_purchase_order", ["id", "tenant_id", "store_id", "po_no", "supplier_name",
                                 "total_amount_cents", "status", "approved_at",
                                 "expected_arrival_date", "completed_at", "cancelled_at",
                                 "created_at", "updated_at"], po_rows)
    o.ins("veh_purchase_order_item", ["id", "tenant_id", "store_id", "po_id", "vehicle_sku_id",
                                      "vin", "unit_price_cents", "status", "created_at",
                                      "updated_at"], po_item_rows)

    # ---- vehicle txns -----------------------------------------------------------
    txn_rows = []
    for u in unit_rows:
        txn_rows.append(dict(id=ids.take("unit_txn"), tenant_id=tenant, store_id=u["store_id"],
                             vehicle_unit_id=u["id"], vin=u["vin"], txn_type="INBOUND",
                             from_status=None, to_status=u["status"], biz_type="VEHICLE_INBOUND",
                             biz_id=u["id"], remark="演示期初入库", created_at=u["inbound_at"],
                             updated_at=u["inbound_at"]))
        if u["pdi_status"] == "PASSED":
            txn_rows.append(dict(id=ids.take("unit_txn"), tenant_id=tenant, store_id=u["store_id"],
                                 vehicle_unit_id=u["id"], vin=u["vin"], txn_type="PDI",
                                 from_status="IN_STOCK", to_status="PDI_PASSED", biz_type="PDI",
                                 biz_id=u["id"], remark="PDI 整备合格",
                                 created_at=u["inbound_at"] + dt.timedelta(days=1),
                                 updated_at=u["inbound_at"] + dt.timedelta(days=1)))

    # ---- sales orders ------------------------------------------------------------
    order_statuses = plan["order_statuses"]
    pre_order_statuses = plan["pre_order_statuses"]
    order_customers = [c for c in customers if not (tenant == 1001 and c == 6002)] or customers
    order_rows, item_rows, delivery_rows, ar_rows, pay_rows, pay_txn_rows = [], [], [], [], [], []
    refund_rows, invoice_rows, cost_rows, esign_rows = [], [], [], []
    new_customer_vehicles = []
    payment_channels = ["BANK_TRANSFER", "AGG_WECHAT", "POS", "AGG_ALIPAY", "CASH"]
    refund_specs = []
    pre_iter = iter(pre_order_statuses)
    unit_iter = iter(order_unit_ids)
    order_seq = 0
    for status in order_statuses:
        order_seq += 1
        oid = ids.take("order")
        month = (order_seq % 12) + 1
        day = 4 + (order_seq % 22)
        created = T(month, day, 10, 0)
        store = stores[order_seq % len(stores)]
        customer = order_customers[order_seq % len(order_customers)]
        consultant = {1101: users["sales1"], 1102: users.get("sales2", users["sales1"]),
                      1103: users.get("sales1")}.get(store, users["sales1"])
        is_pre = False
        if status in pre_order_statuses:
            try:
                next(pre_iter)
                is_pre = True
            except StopIteration:
                is_pre = False
        unit_id = None
        vin = None
        if status not in ("DRAFT", "CANCELLED") and not (is_pre and status in ("PENDING_APPROVAL", "SIGNED", "DEPOSIT_PAID")):
            try:
                unit_id = next(unit_iter)
            except StopIteration:
                unit_id = None
        if unit_id is not None:
            u = unit_by_id[unit_id]
            sku_id = u["vehicle_sku_id"]
            vin = u["vin"]
            price = sku_msrp[sku_id] - rng.choice([300000, 500000, 800000, 1000000])
        else:
            sku_id = sku_list[order_seq % len(sku_list)]
            price = sku_msrp[sku_id] - rng.choice([300000, 500000, 800000])
        mode = "PRE_ORDER" if is_pre else "SPOT"
        payment_method = "FINANCE" if order_seq % 3 == 0 else "FULL"
        signed_at = created + dt.timedelta(days=1) if status not in ("DRAFT", "PENDING_APPROVAL", "CANCELLED") else None
        deposit_paid_at = None
        full_paid_at = None
        delivery_approved_at = None
        delivered_at = None
        cancelled_at = None
        paid = 0
        if status == "DEPOSIT_PAID":
            paid = price // 5
            deposit_paid_at = created + dt.timedelta(days=2)
        elif status in ("FULL_PAID", "DELIVERY_APPROVED", "DELIVERED"):
            paid = price
            full_paid_at = created + dt.timedelta(days=4)
        elif status == "REFUNDING":
            paid = price // 5
            deposit_paid_at = created + dt.timedelta(days=2)
        elif status == "CANCELLED" and order_seq % 2 == 0:
            paid = 500000
            deposit_paid_at = created + dt.timedelta(days=1)
            cancelled_at = created + dt.timedelta(days=5)
        elif status == "CANCELLED":
            cancelled_at = created + dt.timedelta(days=3)
        if status in ("DELIVERY_APPROVED", "DELIVERED"):
            delivery_approved_at = created + dt.timedelta(days=5)
        if status == "DELIVERED":
            delivered_at = created + dt.timedelta(days=7)
        order = dict(id=oid, tenant_id=tenant, store_id=store,
                     order_no=f"SO-2026-{tenant}-{order_seq:03d}",
                     customer_id=customer, sales_consultant_id=consultant,
                     vehicle_unit_id=unit_id, vin=vin, vehicle_sale_price_cents=price,
                     paid_amount_cents=paid, status=status, order_mode=mode,
                     payment_method=payment_method, created_at=created, signed_at=signed_at,
                     deposit_paid_at=deposit_paid_at, full_paid_at=full_paid_at,
                     delivery_approved_at=delivery_approved_at,
                     expected_delivery_date=D(12, 28) if month == 12 else D(month + 1, 20),
                     cancelled_at=cancelled_at, delivered_at=delivered_at, vehicle_sku_id=sku_id,
                     updated_at=delivered_at or cancelled_at or full_paid_at or deposit_paid_at or signed_at or created)
        order_rows.append(order)

        item_rows.append(dict(id=ids.take("order_item"), tenant_id=tenant, store_id=store, order_id=oid,
                              item_type="VEHICLE", item_name=vin or f"整车-{sku_id}", amount_cents=price,
                              is_gift=False, created_at=created, updated_at=created))
        if order_seq % 3 == 0:
            item_rows.append(dict(id=ids.take("order_item"), tenant_id=tenant, store_id=store, order_id=oid,
                                  item_type="ACCESSORY", item_name="全车贴膜", amount_cents=380000,
                                  is_gift=(order_seq % 6 == 0), created_at=created, updated_at=created))
        if order_seq % 5 == 0:
            item_rows.append(dict(id=ids.take("order_item"), tenant_id=tenant, store_id=store, order_id=oid,
                                  item_type="FINANCE_FEE", item_name="金融服务费", amount_cents=300000,
                                  is_gift=False, created_at=created, updated_at=created))

        if unit_id is not None:
            u = unit_by_id[unit_id]
            u["store_id"] = store
            if status == "DELIVERED":
                u["status"] = "DELIVERED"
                u["cert_status"] = "HANDED_OVER"
                u["pdi_status"] = "PASSED"
                u["delivered_at"] = delivered_at
                u["updated_at"] = delivered_at
                txn_rows.append(dict(id=ids.take("unit_txn"), tenant_id=tenant, store_id=store,
                                     vehicle_unit_id=unit_id, vin=vin, txn_type="LOCK",
                                     from_status="IN_STOCK", to_status="SALES_LOCKED",
                                     biz_type="SALES_ORDER", biz_id=oid, remark="销售锁车",
                                     created_at=created, updated_at=created))
                txn_rows.append(dict(id=ids.take("unit_txn"), tenant_id=tenant, store_id=store,
                                     vehicle_unit_id=unit_id, vin=vin, txn_type="DELIVER",
                                     from_status="SALES_LOCKED", to_status="DELIVERED",
                                     biz_type="SALES_ORDER", biz_id=oid, remark="确认交车",
                                     created_at=delivered_at, updated_at=delivered_at))
            else:
                u["status"] = "SALES_LOCKED"
                u["locked_biz_type"] = "SALES_ORDER"
                u["locked_biz_id"] = oid
                u["updated_at"] = created
                txn_rows.append(dict(id=ids.take("unit_txn"), tenant_id=tenant, store_id=store,
                                     vehicle_unit_id=unit_id, vin=vin, txn_type="LOCK",
                                     from_status="IN_STOCK", to_status="SALES_LOCKED",
                                     biz_type="SALES_ORDER", biz_id=oid, remark="销售锁车",
                                     created_at=created, updated_at=created))

        if status == "DELIVERED" and unit_id is not None:
            cv_id = ids.take("cust_vehicle")
            new_customer_vehicles.append(dict(
                id=cv_id, tenant_id=tenant, vin=vin, customer_id=customer,
                vehicle_sku_id=sku_id, brand_name="演示品牌", model_name=f"车型 {sku_id}",
                source_type="SELF_SOLD", sold_store_id=store, sold_order_id=oid,
                delivered_at=delivered_at, created_at=delivered_at,
                last_service_store_id=store, last_service_at=None, last_service_mileage_km=None,
                updated_at=delivered_at))
            delivery_rows.append(dict(id=ids.take("delivery"), tenant_id=tenant, store_id=store,
                                      order_id=oid, vehicle_unit_id=unit_id, vin=vin,
                                      customer_vehicle_id=cv_id, delivered_by=consultant,
                                      delivered_at=delivered_at, certificate_handed_over=True,
                                      accounting_period=f"2026-{month:02d}",
                                      created_at=delivered_at, updated_at=delivered_at))
            invoice_rows.append(dict(id=ids.take("invoice"), tenant_id=tenant, store_id=store,
                                     biz_type="VEHICLE_SALES", biz_id=oid,
                                     invoice_type="MOTOR_VEHICLE_UNIFIED",
                                     invoice_no=f"INV-MV-{tenant}-{oid}", buyer_name="个人客户",
                                     amount_cents=price * 100 // 113,
                                     tax_cents=price - price * 100 // 113,
                                     status="ISSUED", issued_at=delivered_at,
                                     accounting_period=f"2026-{month:02d}",
                                     invoice_direction="OUTPUT", provider="DEMO_TAX",
                                     external_invoice_no=f"EXT-INV-{tenant}-{oid}",
                                     created_at=delivered_at, updated_at=delivered_at))

        ar_id = None
        if status != "DRAFT":
            ar_id = ids.take("ar")
            if status == "CANCELLED":
                if paid > 0:
                    ar_status, recv, paid_at, closed_at = "REFUNDED", paid, deposit_paid_at, cancelled_at
                else:
                    ar_status, recv, paid_at, closed_at = "CLOSED", 0, None, cancelled_at
                due = D(12, 20) if month >= 10 else D(month + 2, 20)
            elif status == "REFUNDING":
                ar_status, recv, paid_at, closed_at = "PARTIAL_PAID", paid, deposit_paid_at, None
                due = D(2, 15, 2027)
            elif status in ("PENDING_APPROVAL", "SIGNED"):
                ar_status, recv, paid_at, closed_at = "UNPAID", 0, None, None
                due = D(2, 15, 2027)
            elif status == "DEPOSIT_PAID":
                ar_status, recv, paid_at, closed_at = "PARTIAL_PAID", paid, deposit_paid_at, None
                due = D(2, 15, 2027)
            else:
                ar_status, recv, paid_at, closed_at = "PAID", price, full_paid_at or delivered_at, None
                due = D(12, 20) if month == 12 else D(month + 1, 10)
            ar_rows.append(dict(id=ar_id, tenant_id=tenant, store_id=store,
                                ar_no=f"AR-{tenant}-{oid}", biz_type="VEHICLE_SALES", biz_id=oid,
                                payer_name=f"客户{customer}", fee_category="BALANCE",
                                receivable_cents=price, received_cents=recv, status=ar_status,
                                due_date=due, paid_at=paid_at, closed_at=closed_at,
                                created_at=created, updated_at=closed_at or paid_at or created))

            if recv > 0:
                pay_id = ids.take("payment_order")
                ch = payment_channels[order_seq % len(payment_channels)]
                pay_rows.append(dict(id=pay_id, tenant_id=tenant, store_id=store,
                                     pay_order_no=f"PAY-{tenant}-{oid}", ar_id=ar_id,
                                     biz_type="VEHICLE_SALES", biz_id=oid, pay_channel=ch,
                                     amount_cents=recv, status="SUCCESS",
                                     confirmed_by=users.get("cashier1"), confirmed_at=paid_at,
                                     paid_at=paid_at, created_at=created, updated_at=paid_at))
                pay_txn_rows.append(dict(id=ids.take("payment_txn"), tenant_id=tenant, store_id=store,
                                         txn_no=f"TXN-{tenant}-{oid}", direction="IN", pay_channel=ch,
                                         pay_order_id=pay_id, ar_id=ar_id, amount_cents=recv,
                                         operator_id=users.get("cashier1"), occurred_at=paid_at,
                                         accounting_period=f"2026-{paid_at.month:02d}",
                                         created_at=paid_at, updated_at=paid_at))
            if status == "CANCELLED" and paid > 0:
                refund_specs.append(dict(store=store, ar_id=ar_id, orig_pay_order=pay_rows[-1]["id"] if pay_rows else 0,
                                         biz_type="VEHICLE_SALES", biz_id=oid, refund_cents=paid - 50000,
                                         penalty_cents=50000, status="SUCCESS",
                                         reason="客户退订", when=cancelled_at, approval_needed=True))
            elif status == "REFUNDING":
                refund_specs.append(dict(store=store, ar_id=ar_id, orig_pay_order=pay_rows[-1]["id"] if pay_rows else 0,
                                         biz_type="VEHICLE_SALES", biz_id=oid, refund_cents=paid,
                                         penalty_cents=0,
                                         status="PENDING_APPROVAL" if order_seq % 2 == 0 else "PROCESSING",
                                         reason="客户申请退订", when=created + dt.timedelta(days=6),
                                         approval_needed=False))

        if status not in ("DRAFT", "PENDING_APPROVAL", "CANCELLED"):
            esign_rows.append(dict(id=ids.take("esign"), tenant_id=tenant, store_id=store,
                                   contract_no=f"CONTRACT-{tenant}-{oid}", contract_type="MAIN",
                                   biz_type="VEHICLE_SALES", biz_id=oid, provider="DEMO_ESIGN",
                                   sign_status="SIGNED" if status != "REFUNDING" else "VOIDED",
                                   sent_at=created + dt.timedelta(hours=2),
                                   signed_at=signed_at,
                                   expires_at=created + dt.timedelta(days=7),
                                   voided_at=created + dt.timedelta(days=6) if status == "REFUNDING" else None,
                                   created_at=created, updated_at=signed_at or created))
        elif status == "DRAFT" and order_seq % 2 == 0:
            esign_rows.append(dict(id=ids.take("esign"), tenant_id=tenant, store_id=store,
                                   contract_no=f"CONTRACT-{tenant}-{oid}", contract_type="MAIN",
                                   biz_type="VEHICLE_SALES", biz_id=oid, provider="DEMO_ESIGN",
                                   sign_status="DRAFT", created_at=created, updated_at=created))
        elif status == "PENDING_APPROVAL" and order_seq % 2 == 0:
            esign_rows.append(dict(id=ids.take("esign"), tenant_id=tenant, store_id=store,
                                   contract_no=f"CONTRACT-{tenant}-{oid}", contract_type="MAIN",
                                   biz_type="VEHICLE_SALES", biz_id=oid, provider="DEMO_ESIGN",
                                   sign_status="SENT", sent_at=created + dt.timedelta(hours=2),
                                   expires_at=created + dt.timedelta(days=7), created_at=created,
                                   updated_at=created))
        elif status == "CANCELLED" and order_seq % 3 == 0:
            esign_rows.append(dict(id=ids.take("esign"), tenant_id=tenant, store_id=store,
                                   contract_no=f"CONTRACT-{tenant}-{oid}", contract_type="MAIN",
                                   biz_type="VEHICLE_SALES", biz_id=oid, provider="DEMO_ESIGN",
                                   sign_status="REJECTED", sent_at=created + dt.timedelta(hours=2),
                                   expires_at=created + dt.timedelta(days=7), created_at=created,
                                   updated_at=created + dt.timedelta(days=1)))

    o.ins("sal_order", ["id", "tenant_id", "store_id", "order_no", "customer_id",
                        "sales_consultant_id", "vehicle_unit_id", "vin",
                        "vehicle_sale_price_cents", "paid_amount_cents", "status", "order_mode",
                        "payment_method", "created_at", "signed_at", "deposit_paid_at",
                        "full_paid_at", "delivery_approved_at", "expected_delivery_date",
                        "cancelled_at", "delivered_at", "vehicle_sku_id", "updated_at"], order_rows)
    o.ins("sal_order_item", ["id", "tenant_id", "store_id", "order_id", "item_type",
                             "item_name", "amount_cents", "is_gift", "created_at",
                             "updated_at"], item_rows)
    if new_customer_vehicles:
        o.ins("mst_customer_vehicle", ["id", "tenant_id", "vin", "customer_id",
                                       "vehicle_sku_id", "brand_name", "model_name",
                                       "source_type", "sold_store_id", "sold_order_id",
                                       "delivered_at", "created_at", "last_service_store_id",
                                       "last_service_at", "last_service_mileage_km",
                                       "updated_at"], new_customer_vehicles)
    if delivery_rows:
        o.ins("sal_delivery_record", ["id", "tenant_id", "store_id", "order_id",
                                      "vehicle_unit_id", "vin", "customer_vehicle_id",
                                      "delivered_by", "delivered_at",
                                      "certificate_handed_over", "accounting_period",
                                      "created_at", "updated_at"], delivery_rows)
    if esign_rows:
        o.ins("ext_esign_contract", ["id", "tenant_id", "store_id", "contract_no",
                                     "contract_type", "biz_type", "biz_id", "provider",
                                     "sign_status", "sent_at", "signed_at", "expires_at",
                                     "voided_at", "created_at", "updated_at"], esign_rows)

    # ---- vehicle cost items ------------------------------------------------------
    for u in unit_rows:
        month = u["inbound_at"].month
        cost_rows.append(dict(id=ids.take("cost"), tenant_id=tenant, store_id=u["store_id"],
                              vehicle_unit_id=u["id"], vin=u["vin"], cost_type="PURCHASE",
                              direction="ADD", amount_cents=u["purchase_price_cents"],
                              biz_occurred_at=u["inbound_at"],
                              accounting_period=f"2026-{month:02d}",
                              biz_type="VEHICLE_INBOUND", biz_id=u["id"], remark="整车采购成本",
                              created_at=u["inbound_at"], updated_at=u["inbound_at"]))
        if u["id"] % 4 == 0:
            cost_rows.append(dict(id=ids.take("cost"), tenant_id=tenant, store_id=u["store_id"],
                                  vehicle_unit_id=u["id"], vin=u["vin"], cost_type="OEM_REBATE",
                                  direction="DEDUCT", amount_cents=300000,
                                  biz_occurred_at=u["inbound_at"] + dt.timedelta(days=20),
                                  accounting_period=f"2026-{month:02d}",
                                  biz_type="REBATE", biz_id=u["id"], remark="主机厂返利",
                                  created_at=u["inbound_at"] + dt.timedelta(days=20),
                                  updated_at=u["inbound_at"] + dt.timedelta(days=20)))
        if u["id"] % 5 == 0:
            cost_rows.append(dict(id=ids.take("cost"), tenant_id=tenant, store_id=u["store_id"],
                                  vehicle_unit_id=u["id"], vin=u["vin"], cost_type="PDI_PREP",
                                  direction="ADD", amount_cents=80000,
                                  biz_occurred_at=u["inbound_at"] + dt.timedelta(days=2),
                                  accounting_period=f"2026-{month:02d}",
                                  biz_type="PDI", biz_id=u["id"], remark="PDI 整备成本",
                                  created_at=u["inbound_at"] + dt.timedelta(days=2),
                                  updated_at=u["inbound_at"] + dt.timedelta(days=2)))
        if u["id"] % 7 == 0:
            cost_rows.append(dict(id=ids.take("cost"), tenant_id=tenant, store_id=u["store_id"],
                                  vehicle_unit_id=u["id"], vin=u["vin"], cost_type="FREIGHT",
                                  direction="ADD", amount_cents=60000,
                                  biz_occurred_at=u["inbound_at"] + dt.timedelta(days=1),
                                  accounting_period=f"2026-{month:02d}",
                                  biz_type="FREIGHT", biz_id=u["id"], remark="整车运费",
                                  created_at=u["inbound_at"] + dt.timedelta(days=1),
                                  updated_at=u["inbound_at"] + dt.timedelta(days=1)))
    o.ins("fin_vehicle_cost_item", ["id", "tenant_id", "store_id", "vehicle_unit_id", "vin",
                                    "cost_type", "direction", "amount_cents", "biz_occurred_at",
                                    "accounting_period", "biz_type", "biz_id", "remark",
                                    "created_at", "updated_at"], cost_rows)

    # ---- vehicle transfer orders -------------------------------------------------
    transfer_statuses = plan["transfer_statuses"]
    transfer_rows, transfer_item_rows = [], []
    t_iter = iter(unit_rows)
    for idx, status in enumerate(transfer_statuses):
        tid = ids.take("transfer")
        month = (idx % 12) + 1
        day = 8 + (idx % 18)
        created = T(month, day, 11, 0)
        from_store = stores[idx % len(stores)]
        to_store = stores[(idx + 1) % len(stores)]
        try:
            u = next(t_iter)
        except StopIteration:
            u = unit_rows[idx % len(unit_rows)]
        approved_at = created + dt.timedelta(days=1) if status in ("APPROVED", "SHIPPED", "RECEIVED") else None
        shipped_at = created + dt.timedelta(days=2) if status in ("SHIPPED", "RECEIVED") else None
        received_at = created + dt.timedelta(days=3) if status == "RECEIVED" else None
        cancelled_at = created + dt.timedelta(days=1) if status == "CANCELLED" else None
        item_status = {"DRAFT": "DRAFT", "PENDING_APPROVAL": "DRAFT", "APPROVED": "DRAFT",
                       "SHIPPED": "SHIPPED", "RECEIVED": "RECEIVED", "CANCELLED": "CANCELLED"}[status]
        transfer_rows.append(dict(id=tid, tenant_id=tenant, store_id=from_store,
                                  transfer_no=f"VTR-2026-{tenant}-{idx + 1:03d}",
                                  from_store_id=from_store, to_store_id=to_store,
                                  total_cost_cents=u["purchase_price_cents"], status=status,
                                  approved_at=approved_at, shipped_at=shipped_at,
                                  received_at=received_at, cancelled_at=cancelled_at,
                                  created_by=users["admin"], created_at=created,
                                  updated_at=received_at or cancelled_at or shipped_at or created))
        transfer_item_rows.append(dict(id=ids.take("transfer_item"), tenant_id=tenant,
                                       store_id=from_store, transfer_order_id=tid,
                                       vehicle_unit_id=u["id"], vin=u["vin"],
                                       vehicle_sku_id=u["vehicle_sku_id"],
                                       cost_cents=u["purchase_price_cents"], status=item_status,
                                       created_at=created, updated_at=created))
        if status in ("SHIPPED", "RECEIVED"):
            txn_rows.append(dict(id=ids.take("unit_txn"), tenant_id=tenant, store_id=from_store,
                                 vehicle_unit_id=u["id"], vin=u["vin"], txn_type="TRANSFER_OUT",
                                 from_status="IN_STOCK", to_status="TRANSFER_LOCKED",
                                 biz_type="TRANSFER", biz_id=tid, remark="跨店调出",
                                 created_at=shipped_at, updated_at=shipped_at))
        if status == "RECEIVED":
            txn_rows.append(dict(id=ids.take("unit_txn"), tenant_id=tenant, store_id=to_store,
                                 vehicle_unit_id=u["id"], vin=u["vin"], txn_type="TRANSFER_IN",
                                 from_status="TRANSFER_LOCKED", to_status="IN_STOCK",
                                 biz_type="TRANSFER", biz_id=tid, remark="跨店调入",
                                 created_at=received_at, updated_at=received_at))
    o.ins("veh_transfer_order", ["id", "tenant_id", "store_id", "transfer_no", "from_store_id",
                                 "to_store_id", "total_cost_cents", "status", "approved_at",
                                 "shipped_at", "received_at", "cancelled_at", "created_by",
                                 "created_at", "updated_at"], transfer_rows)
    o.ins("veh_transfer_order_item", ["id", "tenant_id", "store_id", "transfer_order_id",
                                      "vehicle_unit_id", "vin", "vehicle_sku_id", "cost_cents",
                                      "status", "created_at", "updated_at"], transfer_item_rows)

    # ---- vehicle stocktake orders ------------------------------------------------
    stocktake_statuses = plan["stocktake_statuses"]
    st_rows, st_item_rows = [], []
    for idx, status in enumerate(stocktake_statuses):
        stid = ids.take("stocktake")
        month = (idx % 12) + 1
        day = 20
        created = T(month, day, 17, 0)
        store = stores[idx % len(stores)]
        completed_at = created + dt.timedelta(hours=2) if status == "COMPLETED" else None
        cancelled_at = created + dt.timedelta(hours=1) if status == "CANCELLED" else None
        unit_slice = unit_rows[idx: idx + 4] or unit_rows[:4]
        st_rows.append(dict(id=stid, tenant_id=tenant, store_id=store,
                            stocktake_no=f"VST-2026-{tenant}-{idx + 1:03d}", is_blind=True,
                            book_count=len(unit_slice), counted_count=len(unit_slice),
                            gain_count=0, loss_count=0, status=status,
                            stocktake_date=D(month, day), created_by=users["parts1"],
                            completed_by=users["parts1"] if status == "COMPLETED" else None,
                            completed_at=completed_at, cancelled_at=cancelled_at,
                            created_at=created, updated_at=completed_at or cancelled_at or created))
        for k, u in enumerate(unit_slice):
            diff_type = "MATCH"
            counted = True
            if status == "COMPLETED" and k == len(unit_slice) - 1 and idx % 3 == 0:
                diff_type = "LOSS"
                counted = False
            st_item_rows.append(dict(id=ids.take("stocktake_item"), tenant_id=tenant, store_id=store,
                                     stocktake_id=stid, vehicle_unit_id=u["id"], vin=u["vin"],
                                     book_present=True, counted_present=counted, diff_type=diff_type,
                                     remark="演示盲盘", created_at=created, updated_at=created))
        if status == "COMPLETED" and idx % 4 == 0:
            gain_vin = f"VIN-{tenant}-GAIN-{idx + 1:03d}"
            st_item_rows.append(dict(id=ids.take("stocktake_item"), tenant_id=tenant, store_id=store,
                                     stocktake_id=stid, vehicle_unit_id=None, vin=gain_vin,
                                     book_present=False, counted_present=True, diff_type="GAIN",
                                     remark="盘盈演示", created_at=created, updated_at=created))
            st_rows[-1]["gain_count"] = 1
            st_rows[-1]["counted_count"] = len(unit_slice) + 1
    o.ins("veh_stocktake_order", ["id", "tenant_id", "store_id", "stocktake_no", "is_blind",
                                  "book_count", "counted_count", "gain_count", "loss_count",
                                  "status", "stocktake_date", "created_by", "completed_by",
                                  "completed_at", "cancelled_at", "created_at", "updated_at"], st_rows)
    o.ins("veh_stocktake_order_item", ["id", "tenant_id", "store_id", "stocktake_id",
                                       "vehicle_unit_id", "vin", "book_present", "counted_present",
                                       "diff_type", "remark", "created_at", "updated_at"], st_item_rows)

    # emit final vehicle units and txns
    o.ins("veh_vehicle_unit", ["id", "tenant_id", "store_id", "vin", "vehicle_sku_id",
                               "purchase_price_cents", "cert_status", "status", "damage_status",
                               "pdi_status", "locked_biz_type", "locked_biz_id", "inbound_at",
                               "delivered_at", "version", "created_at", "updated_at"], unit_rows)
    o.ins("veh_vehicle_txn", ["id", "tenant_id", "store_id", "vehicle_unit_id", "vin", "txn_type",
                              "from_status", "to_status", "biz_type", "biz_id", "remark",
                              "created_at", "updated_at"], txn_rows)

    o.ins("fin_receivable", ["id", "tenant_id", "store_id", "ar_no", "biz_type", "biz_id",
                             "payer_name", "fee_category", "receivable_cents", "received_cents",
                             "status", "due_date", "paid_at", "closed_at", "created_at",
                             "updated_at"], ar_rows)
    o.ins("fin_payment_order", ["id", "tenant_id", "store_id", "pay_order_no", "ar_id",
                                "biz_type", "biz_id", "pay_channel", "amount_cents", "status",
                                "confirmed_by", "confirmed_at", "paid_at", "created_at",
                                "updated_at"], pay_rows)
    o.ins("fin_payment_txn", ["id", "tenant_id", "store_id", "txn_no", "direction",
                              "pay_channel", "pay_order_id", "ar_id", "amount_cents",
                              "operator_id", "occurred_at", "accounting_period", "created_at",
                              "updated_at"], pay_txn_rows)
    if invoice_rows:
        o.ins("fin_invoice_record", ["id", "tenant_id", "store_id", "biz_type", "biz_id",
                                     "invoice_type", "invoice_no", "buyer_name", "amount_cents",
                                     "tax_cents", "status", "issued_at", "accounting_period",
                                     "invoice_direction", "provider", "external_invoice_no",
                                     "created_at", "updated_at"], invoice_rows)
    return dict(orders=order_rows, refund_specs=refund_specs, units=unit_by_id,
                order_units=order_unit_ids, deliveries=delivery_rows, ar_rows=ar_rows,
                pay_rows=pay_rows, esign_rows=esign_rows, transfer_rows=transfer_rows,
                stocktake_rows=st_rows, po_rows=po_rows, txn_count=len(txn_rows))




def veh_pool(cfg):
    if cfg["tenant"] == 1001:
        rows = [
            (6001, 6501, "VIN-DEMO-AFT-001", "浙A·DEMO01"),
            (6002, 6591, "VIN-DEMO-RET-SELF", "浙A·DEMO02"),
            (6003, 6592, "VIN-DEMO-RET-CROSS", "浙A·DEMO03"),
            (6001, 6593, "VIN-DEMO-RET-DORMANT", "浙A·DEMO04"),
            (6002, 6594, "VIN-DEMO-RET-OLD", "浙A·DEMO05"),
            (6003, 6595, "VIN-DEMO-CRM-DEC", "浙A·DEMO06"),
            (6011, 6604, "VIN-DEMO-CV-004", "浙A·D1001"),
            (6012, 6605, "VIN-DEMO-CV-005", "浙A·D1002"),
            (6013, 6606, "VIN-DEMO-CV-006", "浙A·D1003"),
            (6014, 6607, "VIN-DEMO-CV-007", "浙A·D1004"),
            (6016, 6608, "VIN-DEMO-CV-008", "浙A·D1005"),
            (6017, 6609, "VIN-DEMO-CV-009", "浙A·D1006"),
            (6015, 6610, "VIN-DEMO-CV-010", "浙A·D1007"),
            (6002, 6611, "VIN-DEMO-CV-011", "浙A·D1008"),
            (6003, 6612, "VIN-DEMO-CV-012", "浙A·D1009"),
        ]
        return rows
    return [
        (6101, 6709, "VIN-B1-CV-009", "蒙A·B001"),
        (6151, 6701, "VIN-B1-CV-001", "蒙A·B002"),
        (6152, 6702, "VIN-B1-CV-002", "蒙A·B003"),
        (6153, 6703, "VIN-B1-CV-003", "蒙A·B004"),
        (6154, 6704, "VIN-B1-CV-004", "蒙A·B005"),
        (6156, 6705, "VIN-B1-CV-005", "蒙A·B006"),
        (6157, 6706, "VIN-B1-CV-006", "蒙A·B007"),
        (6158, 6707, "VIN-B1-CV-007", "蒙A·B008"),
        (6159, 6708, "VIN-B1-CV-008", "蒙A·B009"),
        (6155, 6710, "VIN-B1-CV-010", "蒙A·B010"),
        (6151, 6711, "VIN-B1-CV-011", "蒙A·B011"),
        (6153, 6712, "VIN-B1-CV-012", "蒙A·B012"),
    ]


def gen_aftersales(o, cfg, ids, plan, approval_candidates):
    tenant = cfg["tenant"]
    stores = cfg["stores"]
    users = cfg["users"]
    pool = veh_pool(cfg)
    advisor_map = {s: users["sa1"] for s in stores}
    if tenant == 1001:
        advisor_map[1103] = users.get("sa3", users["sa1"])
    part_skus = [4301, 4302, 4303, 4317, 4320, 4323] if tenant == 1001 else [4351, 4352, 4353, 4354]
    part_info = {
        4301: ("PART-OIL-FILTER", "原厂机油滤清器", 8000, 4000),
        4302: ("PART-BRAKE-FRONT", "原厂前刹车片", 30000, 12000),
        4303: ("PART-AIR-FILTER", "原厂空调滤芯", 9000, 4500),
        4317: ("PART-SPARK-IRIDIUM", "原厂铱金火花塞", 8500, 3600),
        4320: ("PART-WIPER-FRONT-24", "前雨刮片 24 寸", 9500, 4200),
        4323: ("PART-FLUID-BRAKE-DOT4", "DOT4 刹车油 1L", 5500, 2400),
        4351: ("B-PART-OIL-FILTER", "原厂机油滤清器", 8000, 4500),
        4352: ("B-PART-OIL-FILTER-PREMIUM", "长效机油滤清器", 9500, 5200),
        4353: ("B-PART-BRAKE-FRONT", "原厂前刹车片", 30000, 12500),
        4354: ("B-PART-AIR-FILTER", "原厂空调滤芯", 9000, 4500),
    }
    repair_types = ["MAINTENANCE", "REPAIR", "ACCIDENT", "WARRANTY", "PDI_INSTALL", "REWORK"]

    # receptions
    rec_rows = []
    rec_statuses = plan["reception_statuses"]
    for i, status in enumerate(rec_statuses):
        rid = ids.take("aft_reception")
        month = (i % 12) + 1
        day = 6 + (i % 18)
        arrived = T(month, day, 9, 20)
        cust, cv, vin, plate = pool[i % len(pool)]
        store = stores[i % len(stores)]
        rec_rows.append(dict(id=rid, tenant_id=tenant, store_id=store,
                             reception_no=f"RC-2026-{tenant}-{i + 1:03d}", customer_id=cust,
                             customer_vehicle_id=cv, vin=vin, plate_no=plate,
                             service_advisor_id=advisor_map[store], mileage_km=8000 + i * 1200,
                             fuel_level_pct=50 + (i % 5) * 10, customer_complaint="常规保养/检查",
                             status=status, arrived_at=arrived,
                             converted_at=arrived + dt.timedelta(minutes=10) if status == "CONVERTED" else None,
                             cancelled_at=arrived + dt.timedelta(minutes=30) if status == "CANCELLED" else None,
                             created_at=arrived, updated_at=arrived))
    o.ins("aft_reception", ["id", "tenant_id", "store_id", "reception_no", "customer_id",
                            "customer_vehicle_id", "vin", "plate_no", "service_advisor_id",
                            "mileage_km", "fuel_level_pct", "customer_complaint", "status",
                            "arrived_at", "converted_at", "cancelled_at", "created_at",
                            "updated_at"], rec_rows)

    # work orders
    wo_rows, labor_rows, wo_part_rows, ar_rows, pay_rows, pay_txn_rows, esign_rows = [], [], [], [], [], [], []
    wo_statuses = plan["wo_statuses"]
    wo_info = []
    for i, status in enumerate(wo_statuses):
        wo_id = ids.take("wo")
        month = (i % 12) + 1
        day = 7 + (i % 17)
        created = T(month, day, 9, 40)
        store = stores[i % len(stores)]
        cust, cv, vin, plate = pool[i % len(pool)]
        advisor = advisor_map[store]
        tech = users["tech1"]
        qc = users["qc1"]
        repair_type = repair_types[i % len(repair_types)]
        labor_amount = 12000 + (i % 5) * 5000
        labor_hours = 1.0 + (i % 3) * 0.5
        part_sku = part_skus[i % len(part_skus)]
        pcode, pname, psale, pcost = part_info[part_sku]
        part_qty = 1 + (i % 2)
        part_amount = psale * part_qty
        has_part = (i % 3 != 0)
        part_total = part_amount if has_part else 0
        labor_total = labor_amount
        receivable = labor_total + part_total
        paid = receivable if status in ("CLOSED", "SETTLED") and not (status == "SETTLED" and i % 4 == 0) else 0
        dispatched_at = created + dt.timedelta(hours=1) if status not in ("RECEPTION", "ESTIMATED", "CANCELLED") else None
        repair_started_at = created + dt.timedelta(hours=2) if status in ("IN_REPAIR", "QC_PASSED", "SETTLED", "CLOSED") else None
        qc_at = created + dt.timedelta(hours=3) if status in ("QC_PASSED", "SETTLED", "CLOSED") else None
        settled_at = created + dt.timedelta(hours=4) if status in ("SETTLED", "CLOSED") else None
        closed_at = created + dt.timedelta(hours=5) if status == "CLOSED" else None
        cancelled_at = created + dt.timedelta(hours=1) if status == "CANCELLED" else None
        wo = dict(id=wo_id, tenant_id=tenant, store_id=store, wo_no=f"WO-2026-{tenant}-{i + 1:03d}",
                  reception_id=None, orig_wo_id=None, customer_id=cust, customer_vehicle_id=cv,
                  vin=vin, plate_no=plate, service_advisor_id=advisor, repair_type=repair_type,
                  is_waiting_parts=(i % 7 == 0 and status == "DISPATCHED"),
                  has_pending_addendum=(i % 9 == 0 and status == "ESTIMATED"),
                  labor_total_cents=labor_total, part_total_cents=part_total,
                  discount_cents=0, receivable_total_cents=receivable, paid_total_cents=paid,
                  status=status, dispatched_at=dispatched_at, repair_started_at=repair_started_at,
                  promised_finish_at=created + dt.timedelta(hours=8), qc_by=qc if qc_at else None,
                  qc_at=qc_at, settled_at=settled_at, closed_at=closed_at,
                  cancelled_at=cancelled_at, created_at=created,
                  updated_at=closed_at or cancelled_at or settled_at or qc_at or repair_started_at or dispatched_at or created)
        wo_rows.append(wo)
        wo_info.append(dict(id=wo_id, store=store, status=status, created=created,
                            customer=cust, cv=cv, vin=vin, receivable=receivable, paid=paid,
                            repair_type=repair_type, month=month))

        labor_rows.append(dict(id=ids.take("labor"), tenant_id=tenant, store_id=store, wo_id=wo_id,
                               labor_code="OIL_CHANGE" if i % 2 == 0 else "GENERAL_CHECK",
                               labor_name="常规保养工时" if i % 2 == 0 else "综合检查工时",
                               std_hours=labor_hours, hour_price_cents=int(labor_amount / labor_hours),
                               discount_cents=0, amount_cents=labor_amount, payer_type="CUSTOMER",
                               payer_id=cust, is_addendum=False, addendum_confirmed=True,
                               technician_id=tech,
                               status="COMPLETED" if status in ("QC_PASSED", "SETTLED", "CLOSED") else "PENDING",
                               created_at=created, updated_at=created))
        if has_part:
            wo_part_rows.append(dict(id=ids.take("wo_part"), tenant_id=tenant, store_id=store,
                                     wo_id=wo_id, part_sku_id=part_sku, part_code=pcode,
                                     part_name=pname, req_qty=part_qty,
                                     issued_qty=part_qty if status in ("QC_PASSED", "SETTLED", "CLOSED") else 0,
                                     returned_qty=0, sale_price_cents=psale,
                                     fifo_cost_total_cents=pcost * part_qty, discount_cents=0,
                                     amount_cents=part_amount, payer_type="CUSTOMER", payer_id=cust,
                                     is_addendum=False, addendum_confirmed=True,
                                     created_at=created, updated_at=created))

        # receivable + payment for settled/closed
        if status in ("SETTLED", "CLOSED"):
            ar_id = ids.take("ar")
            wo_info[-1]["ar_id"] = ar_id
            ar_status = "PAID" if paid > 0 else "UNPAID"
            ar_rows.append(dict(id=ar_id, tenant_id=tenant, store_id=store,
                                ar_no=f"AR-WO-{tenant}-{wo_id}", biz_type="WORK_ORDER", biz_id=wo_id,
                                payer_name=f"客户{cust}", fee_category="AFTERSALES_SETTLE",
                                receivable_cents=receivable, received_cents=paid, status=ar_status,
                                due_date=D(2, 15, 2027) if ar_status == "UNPAID" else D(12, 25),
                                paid_at=settled_at if paid > 0 else None, closed_at=None,
                                created_at=created, updated_at=settled_at or created))
            if paid > 0:
                po_id = ids.take("payment_order")
                wo_info[-1]["pay_order_id"] = po_id
                ch = ["BANK_TRANSFER", "AGG_WECHAT", "CASH", "POS"][i % 4]
                pay_rows.append(dict(id=po_id, tenant_id=tenant, store_id=store,
                                     pay_order_no=f"PAY-WO-{tenant}-{wo_id}", ar_id=ar_id,
                                     biz_type="WORK_ORDER", biz_id=wo_id, pay_channel=ch,
                                     amount_cents=paid, status="SUCCESS",
                                     confirmed_by=users.get("cashier1"), confirmed_at=settled_at,
                                     paid_at=settled_at, created_at=created, updated_at=settled_at))
                pay_txn_rows.append(dict(id=ids.take("payment_txn"), tenant_id=tenant, store_id=store,
                                         txn_no=f"TXN-WO-{tenant}-{wo_id}", direction="IN",
                                         pay_channel=ch, pay_order_id=po_id, ar_id=ar_id,
                                         amount_cents=paid, operator_id=users.get("cashier1"),
                                         occurred_at=settled_at,
                                         accounting_period=f"2026-{settled_at.month:02d}",
                                         created_at=settled_at, updated_at=settled_at))

        # after-sales authorization e-sign for dispatched+
        if status not in ("RECEPTION", "ESTIMATED", "CANCELLED"):
            sign_status = "SIGNED"
            if i % 7 == 0:
                sign_status = "SENT"
            elif i % 11 == 0:
                sign_status = "REJECTED"
            elif i % 13 == 0:
                sign_status = "EXPIRED"
            esign_rows.append(dict(id=ids.take("esign"), tenant_id=tenant, store_id=store,
                                   contract_no=f"AFT-ESIGN-{tenant}-{wo_id}", contract_type="MAIN",
                                   biz_type="AFTERSALES_AUTH", biz_id=wo_id, provider="DEMO_ESIGN",
                                   sign_status=sign_status, sent_at=created + dt.timedelta(minutes=30),
                                   signed_at=created + dt.timedelta(hours=1) if sign_status == "SIGNED" else None,
                                   expires_at=created + dt.timedelta(days=3),
                                   created_at=created, updated_at=created))

    o.ins("aft_work_order", ["id", "tenant_id", "store_id", "wo_no", "reception_id", "orig_wo_id",
                             "customer_id", "customer_vehicle_id", "vin", "plate_no",
                             "service_advisor_id", "repair_type", "is_waiting_parts",
                             "has_pending_addendum", "labor_total_cents", "part_total_cents",
                             "discount_cents", "receivable_total_cents", "paid_total_cents",
                             "status", "dispatched_at", "repair_started_at", "promised_finish_at",
                             "qc_by", "qc_at", "settled_at", "closed_at", "cancelled_at",
                             "created_at", "updated_at"], wo_rows)
    o.ins("aft_work_order_labor", ["id", "tenant_id", "store_id", "wo_id", "labor_code",
                                   "labor_name", "std_hours", "hour_price_cents", "discount_cents",
                                   "amount_cents", "payer_type", "payer_id", "is_addendum",
                                   "addendum_confirmed", "technician_id", "status", "created_at",
                                   "updated_at"], labor_rows)
    o.ins("aft_work_order_part", ["id", "tenant_id", "store_id", "wo_id", "part_sku_id",
                                  "part_code", "part_name", "req_qty", "issued_qty", "returned_qty",
                                  "sale_price_cents", "fifo_cost_total_cents", "discount_cents",
                                  "amount_cents", "payer_type", "payer_id", "is_addendum",
                                  "addendum_confirmed", "created_at", "updated_at"], wo_part_rows)
    if esign_rows:
        o.ins("ext_esign_contract", ["id", "tenant_id", "store_id", "contract_no", "contract_type",
                                     "biz_type", "biz_id", "provider", "sign_status", "sent_at",
                                     "signed_at", "expires_at", "created_at", "updated_at"], esign_rows)
    if ar_rows:
        o.ins("fin_receivable", ["id", "tenant_id", "store_id", "ar_no", "biz_type", "biz_id",
                                 "payer_name", "fee_category", "receivable_cents", "received_cents",
                                 "status", "due_date", "paid_at", "closed_at", "created_at",
                                 "updated_at"], ar_rows)
    if pay_rows:
        o.ins("fin_payment_order", ["id", "tenant_id", "store_id", "pay_order_no", "ar_id",
                                    "biz_type", "biz_id", "pay_channel", "amount_cents", "status",
                                    "confirmed_by", "confirmed_at", "paid_at", "created_at",
                                    "updated_at"], pay_rows)
        o.ins("fin_payment_txn", ["id", "tenant_id", "store_id", "txn_no", "direction",
                                  "pay_channel", "pay_order_id", "ar_id", "amount_cents",
                                  "operator_id", "occurred_at", "accounting_period", "created_at",
                                  "updated_at"], pay_txn_rows)

    # reversals
    rev_statuses = plan["reversal_statuses"]
    rev_rows = []
    rev_info = []
    closed_wos = [w for w in wo_info if w["status"] == "CLOSED"] or wo_info
    for i, status in enumerate(rev_statuses):
        rid = ids.take("reversal")
        w = closed_wos[i % len(closed_wos)]
        created = w["created"] + dt.timedelta(hours=6)
        orig = w["receivable"]
        new_amt = orig - 1000 if i % 2 == 0 else orig + 1000
        refund_c = max(orig - new_amt, 0)
        supp_c = max(new_amt - orig, 0)
        approved_at = created + dt.timedelta(hours=1) if status in ("APPROVED", "COMPLETED") else None
        completed_at = created + dt.timedelta(hours=2) if status == "COMPLETED" else None
        cancelled_at = created + dt.timedelta(hours=1) if status in ("CANCELLED", "REJECTED") else None
        rev_rows.append(dict(id=rid, tenant_id=tenant, store_id=w["store"], wo_id=w["id"],
                             reason="演示反结算", status=status,
                             original_receivable_cents=orig, new_receivable_cents=new_amt,
                             refund_cents=refund_c, supplement_cents=supp_c,
                             created_at=created, approved_at=approved_at,
                             completed_at=completed_at, cancelled_at=cancelled_at,
                             updated_at=completed_at or cancelled_at or approved_at or created))
        rev_info.append(dict(id=rid, wo_id=w["id"], store=w["store"], status=status,
                             refund=refund_c, supplement=supp_c, when=completed_at or created))
        if status == "PENDING":
            approval_candidates.append(dict(biz_type="AFTER_REVERSAL", biz_id=w["id"],
                                            biz_no=w["vin"], store_id=w["store"],
                                            applicant_id=w["customer"] and users["sa1"],
                                            title=f"反结算审批 {w['vin']}", rule_id=None,
                                            total_steps=2, status="PENDING", current_step=1,
                                            created_at=created, summary_json=None))
    o.ins("aft_work_order_reversal", ["id", "tenant_id", "store_id", "wo_id", "reason", "status",
                                      "original_receivable_cents", "new_receivable_cents",
                                      "refund_cents", "supplement_cents", "created_at",
                                      "approved_at", "completed_at", "cancelled_at",
                                      "updated_at"], rev_rows)
    return dict(wos=wo_info, reversals=rev_info)


def gen_parts_ops(o, cfg, ids, ledger, plan, approval_candidates):
    tenant = cfg["tenant"]
    stores = cfg["stores"]
    users = cfg["users"]
    suppliers = cfg["suppliers"]
    ref_cost = {
        4301: 4500, 4302: 12500, 4303: 4500, 4311: 5200, 4313: 17000, 4315: 5500,
        4317: 3600, 4320: 4200, 4323: 2400,
        4351: 4500, 4352: 5200, 4353: 12500, 4354: 4500, 4355: 5500,
    }
    if tenant == 1001:
        wh_skus = {
            5504: [4301, 4302, 4303, 4317, 4320, 4323],
            5505: [4301, 4302, 4303, 4317, 4320, 4323],
            5506: [4311, 4313, 4315, 4317, 4320, 4323],
        }
        wh_store = {5504: 1103, 5505: 1102, 5506: 1101}
        sku_list = [4301, 4302, 4303, 4317, 4320, 4323]
        wh_for_store = {1101: 5506, 1102: 5505, 1103: 5504}
    else:
        wh_skus = {5551: [4351, 4352, 4353, 4354], 5553: [4351, 4352, 4353, 4355]}
        wh_store = {5551: 1201, 5553: 1202}
        sku_list = [4351, 4352, 4353, 4354]
        wh_for_store = {1201: 5551, 1202: 5553}
    all_whs = list(wh_skus.keys())
    keeper = users["parts1"]
    gfinance = users.get("gfinance", users["admin"])

    # ---- historical consumed batches + recent open batches ----------------------
    hist_months = list(range(1, 12))
    for wh in all_whs:
        for sku in wh_skus[wh][:3]:
            for m in hist_months:
                when = T(m, 12, 10, 0)
                qty = 10
                b = ledger.add_batch(wh_store[wh], wh, sku, qty, ref_cost[sku], when,
                                     f"B-HIST-{tenant}-{wh}-{sku}-{m}", source_type="PURCHASE_IN",
                                     source_biz_id=1, biz_type="PART_PURCHASE", biz_id=1,
                                     biz_no=f"PO-HIST-{tenant}-{wh}-{sku}-{m}", txn_type="PURCHASE_IN")
                ledger.issue(wh_store[wh], wh, sku, qty, T(m, 20, 15, 0), "WO_ISSUE",
                             "WORK_ORDER", 7001, f"WO-HIST-{tenant}-{m}")
        for sku in wh_skus[wh]:
            ledger.add_batch(wh_store[wh], wh, sku, 20, ref_cost[sku], T(11, 15, 10, 0),
                             f"B-OPEN-{tenant}-{wh}-{sku}", source_type="PURCHASE_IN",
                             source_biz_id=1, biz_type="PART_PURCHASE", biz_id=1,
                             biz_no=f"PO-OPEN-{tenant}-{wh}-{sku}", txn_type="PURCHASE_IN")

    # ---- purchase orders / receipts / returns / payables ------------------------
    po_plan = plan["part_po_plan"]  # list of (status, n_items)
    po_rows, po_item_rows, receipt_rows, receipt_item_rows = [], [], [], []
    return_rows, return_item_rows = [], []
    payable_rows, pay_rows, pay_txn_rows = [], [], []
    receipts_info = []  # (receipt_id, store, supplier, payable, po_id, items[(receipt_item_id, po_item_id, batch_id, sku, qty, cost)])
    po_seq = 0
    for status, n_items in po_plan:
        po_id = ids.take("part_po")
        po_seq += 1
        month = (po_seq % 12) + 1
        day = 2 + (po_seq % 18)
        created = T(month, day, 9, 15)
        store = stores[po_seq % len(stores)]
        wh = wh_for_store[store]
        po_sku_list = wh_skus[wh]
        supplier = suppliers[po_seq % len(suppliers)]
        if supplier == (6213 if tenant == 1001 else 6252):
            supplier = suppliers[0]
        scope = "GROUP_CENTRAL" if po_seq % 4 == 0 else "STORE"
        target_store = stores[(po_seq + 1) % len(stores)] if scope == "GROUP_CENTRAL" else store
        settlement_owner = "GROUP" if scope == "GROUP_CENTRAL" else "TARGET_STORE"
        freight = 20000 if po_seq % 3 == 0 else 0
        items = []
        total = freight
        for k in range(n_items):
            sku = po_sku_list[(po_seq + k) % len(po_sku_list)]
            qty = 5 + (po_seq + k) % 20
            included = ref_cost[sku] * 113 // 100
            excluded = included * 100 // 113
            total += qty * included
            items.append(dict(id=ids.take("part_po_item"), tenant_id=tenant, store_id=store,
                              po_id=po_id, part_sku_id=sku, qty=qty, received_qty=0,
                              tax_rate=0.13, tax_included_price_cents=included,
                              tax_excluded_price_cents=excluded, created_at=created,
                              updated_at=created))
        approved_at = created + dt.timedelta(hours=3) if status in ("APPROVED", "PARTIAL_RECEIVED", "COMPLETED") else None
        completed_at = created + dt.timedelta(days=2) if status == "COMPLETED" else None
        cancelled_at = created + dt.timedelta(hours=2) if status == "CANCELLED" else None
        apr_id = None
        if status in ("PENDING_APPROVAL", "APPROVED", "PARTIAL_RECEIVED", "COMPLETED"):
            apr_id = ids.take("apr_instance")
            if status == "PENDING_APPROVAL":
                approval_candidates.append(dict(instance_id=apr_id, biz_type="PART_PURCHASE",
                                                biz_id=po_id,
                                                biz_no=f"APO-2026-{tenant}-{po_seq:03d}",
                                                store_id=store, applicant_id=keeper,
                                                title=f"配件采购审批 APO-2026-{tenant}-{po_seq:03d}",
                                                rule_id=8007 if tenant == 1001 else 8207,
                                                total_steps=1 if total < 5000000 else 2,
                                                status="PENDING", current_step=1,
                                                created_at=created,
                                                summary_json={"amount_cents": total}))
            else:
                steps = 1 if total < 5000000 else 2
                approval_candidates.append(dict(instance_id=apr_id, biz_type="PART_PURCHASE",
                                                biz_id=po_id,
                                                biz_no=f"APO-2026-{tenant}-{po_seq:03d}",
                                                store_id=store, applicant_id=keeper,
                                                title=f"配件采购审批 APO-2026-{tenant}-{po_seq:03d}",
                                                rule_id=8007 if tenant == 1001 else 8207,
                                                total_steps=steps, status="APPROVED",
                                                current_step=steps, created_at=created,
                                                summary_json={"amount_cents": total}))
        po_rows.append(dict(id=po_id, tenant_id=tenant, store_id=store, purchase_scope=scope,
                            target_store_id=target_store, po_no=f"APO-2026-{tenant}-{po_seq:03d}",
                            supplier_id=supplier, warehouse_id=wh,
                            tax_included_total_cents=total, freight_cents=freight,
                            status=status, created_at=created, approved_at=approved_at,
                            expected_arrival_date=D(12, 28) if month == 12 else D(month + 1, 10),
                            completed_at=completed_at, cancelled_at=cancelled_at,
                            settlement_owner=settlement_owner, approval_instance_id=apr_id,
                            created_by=keeper, freight_allocated_cents=0,
                            updated_at=completed_at or cancelled_at or approved_at or created))
        po_item_rows.extend(items)

        # receipts for PARTIAL_RECEIVED / COMPLETED
        if status in ("PARTIAL_RECEIVED", "COMPLETED"):
            recv_at = created + dt.timedelta(days=1)
            rec_id = ids.take("part_receipt")
            goods = 0
            freight_alloc = freight if status == "COMPLETED" else freight // 2
            ritems = []
            ritem_info = []
            for k, it in enumerate(items):
                if status == "PARTIAL_RECEIVED" and k > 0:
                    continue
                rqty = it["qty"] if status == "COMPLETED" else max(1, it["qty"] // 2)
                it["received_qty"] = rqty
                goods += rqty * it["tax_included_price_cents"]
                fl = freight_alloc if k == 0 else 0
                unit_cost = (it["tax_excluded_price_cents"] * rqty + fl) // rqty
                batch = ledger.add_batch(wh_store[wh] if tenant == 1002 and store == 1201 else store,
                                         wh, it["part_sku_id"], rqty, unit_cost, recv_at,
                                         f"B-{tenant}-{rec_id}-{k}", source_type="PURCHASE_IN",
                                         source_biz_id=rec_id, biz_type="PART_PURCHASE",
                                         biz_id=po_id, biz_no=f"APO-2026-{tenant}-{po_seq:03d}",
                                         txn_type="PURCHASE_IN")
                ritem = dict(id=ids.take("part_receipt_item"), tenant_id=tenant, store_id=store,
                             receipt_id=rec_id, po_item_id=it["id"], part_sku_id=it["part_sku_id"],
                             qty=rqty, freight_allocated_cents=fl, unit_cost_cents=unit_cost,
                             batch_id=batch["id"], created_at=recv_at, updated_at=recv_at)
                ritems.append(ritem)
                ritem_info.append((ritem["id"], it["id"], batch["id"], it["part_sku_id"], rqty,
                                   it["tax_included_price_cents"], it["tax_excluded_price_cents"], fl))
            payable_cents = goods + freight_alloc
            receipt_rows.append(dict(id=rec_id, tenant_id=tenant, store_id=store, po_id=po_id,
                                     receipt_no=f"APR-2026-{tenant}-{rec_id}", goods_tax_included_cents=goods,
                                     freight_allocated_cents=freight_alloc, payable_cents=payable_cents,
                                     received_by=keeper, received_at=recv_at, created_at=recv_at,
                                     updated_at=recv_at))
            receipt_item_rows.extend(ritems)
            receipts_info.append(dict(id=rec_id, store=store, supplier=supplier, payable=payable_cents,
                                      po_id=po_id, items=ritem_info, when=recv_at, wh=wh,
                                      target_store=target_store, settlement_owner=settlement_owner))

    # returns against some completed receipts
    return_plan = plan["part_return_count"]
    for i in range(return_plan):
        if not receipts_info:
            break
        rc = receipts_info[i % len(receipts_info)]
        ritem = rc["items"][0]
        ret_id = ids.take("part_return")
        when = rc["when"] + dt.timedelta(days=3)
        qty = 1
        reduction = ritem[5] * qty
        ledger.issue(rc["store"], rc["wh"], ritem[3], qty, when, "PURCHASE_RETURN",
                     "PART_PURCHASE_RETURN", ret_id, f"RET-2026-{tenant}-{ret_id}")
        return_rows.append(dict(id=ret_id, tenant_id=tenant, store_id=rc["store"], po_id=rc["po_id"],
                                receipt_id=rc["id"], supplier_id=rc["supplier"],
                                return_no=f"RET-2026-{tenant}-{ret_id}", reason="破损退货",
                                total_payable_reduction_cents=reduction, returned_at=when,
                                created_by=keeper, created_at=when, updated_at=when))
        return_item_rows.append(dict(id=ids.take("part_return_item"), tenant_id=tenant,
                                     store_id=rc["store"], return_id=ret_id,
                                     receipt_item_id=ritem[0], po_item_id=ritem[1],
                                     batch_id=ritem[2], part_sku_id=ritem[3], qty=qty,
                                     freight_per_unit_cents=0, payable_reduction_cents=reduction,
                                     created_at=when, updated_at=when))
        rc["payable"] = max(0, rc["payable"] - reduction)
        rc["reduced"] = True

    # payables + payments
    for i, rc in enumerate(receipts_info):
        payable_id = ids.take("payable")
        original = rc["payable"]
        adjusted = rc["payable"]
        mode = i % 4  # 0 PAID, 1 PARTIAL, 2 UNPAID, 3 PAID
        pay_when = rc["when"] + dt.timedelta(days=5)
        if adjusted <= 0:
            status, paid_amt, paid_at = "CLOSED", 0, None
        elif mode == 0 or mode == 3:
            status, paid_amt, paid_at = "PAID", adjusted, pay_when
        elif mode == 1:
            status, paid_amt, paid_at = "PARTIAL_PAID", adjusted // 2, None
        else:
            status, paid_amt, paid_at = "UNPAID", 0, None
        due = D(1, 15, 2027) if status in ("UNPAID", "PARTIAL_PAID") else rc["when"].date() + dt.timedelta(days=10)
        payable_rows.append(dict(id=payable_id, tenant_id=tenant, store_id=rc["store"],
                                 payable_no=f"AP-{tenant}-{rc['id']}", supplier_id=rc["supplier"],
                                 biz_type="PART_PURCHASE_RECEIPT", biz_id=rc["id"],
                                 original_amount_cents=original, adjusted_amount_cents=adjusted,
                                 paid_amount_cents=paid_amt, status=status, due_date=due,
                                 paid_at=paid_at, closed_at=pay_when if status == "CLOSED" else None,
                                 created_at=rc["when"], updated_at=paid_at or rc["when"]))
        if paid_amt > 0:
            po_id = ids.take("payment_order")
            pay_rows.append(dict(id=po_id, tenant_id=tenant, store_id=rc["store"],
                                 pay_order_no=f"PAY-AP-{tenant}-{payable_id}", payable_id=payable_id,
                                 biz_type="PART_PURCHASE_RECEIPT", biz_id=rc["id"],
                                 pay_channel="BANK_TRANSFER", amount_cents=paid_amt, status="SUCCESS",
                                 confirmed_by=gfinance, confirmed_at=pay_when, paid_at=pay_when,
                                 created_at=rc["when"], updated_at=pay_when))
            pay_txn_rows.append(dict(id=ids.take("payment_txn"), tenant_id=tenant,
                                     store_id=rc["store"], txn_no=f"TXN-AP-{tenant}-{payable_id}",
                                     direction="OUT", pay_channel="BANK_TRANSFER",
                                     pay_order_id=po_id, payable_id=payable_id,
                                     amount_cents=paid_amt, operator_id=gfinance,
                                     occurred_at=pay_when,
                                     accounting_period=f"2026-{pay_when.month:02d}",
                                     created_at=pay_when, updated_at=pay_when))

    o.ins("aft_part_purchase_order", ["id", "tenant_id", "store_id", "purchase_scope",
                                      "target_store_id", "po_no", "supplier_id", "warehouse_id",
                                      "tax_included_total_cents", "freight_cents", "status",
                                      "created_at", "approved_at", "expected_arrival_date",
                                      "completed_at", "cancelled_at", "settlement_owner",
                                      "approval_instance_id", "created_by",
                                      "freight_allocated_cents", "updated_at"], po_rows)
    o.ins("aft_part_purchase_order_item", ["id", "tenant_id", "store_id", "po_id", "part_sku_id",
                                           "qty", "received_qty", "tax_rate",
                                           "tax_included_price_cents",
                                           "tax_excluded_price_cents", "created_at",
                                           "updated_at"], po_item_rows)
    if receipt_rows:
        o.ins("aft_part_purchase_receipt", ["id", "tenant_id", "store_id", "po_id", "receipt_no",
                                            "goods_tax_included_cents", "freight_allocated_cents",
                                            "payable_cents", "received_by", "received_at",
                                            "created_at", "updated_at"], receipt_rows)
        o.ins("aft_part_purchase_receipt_item", ["id", "tenant_id", "store_id", "receipt_id",
                                                 "po_item_id", "part_sku_id", "qty",
                                                 "freight_allocated_cents", "unit_cost_cents",
                                                 "batch_id", "created_at", "updated_at"],
              receipt_item_rows)
    if return_rows:
        o.ins("aft_part_purchase_return", ["id", "tenant_id", "store_id", "po_id", "receipt_id",
                                           "supplier_id", "return_no", "reason",
                                           "total_payable_reduction_cents", "returned_at",
                                           "created_by", "created_at", "updated_at"], return_rows)
        o.ins("aft_part_purchase_return_item", ["id", "tenant_id", "store_id", "return_id",
                                                "receipt_item_id", "po_item_id", "batch_id",
                                                "part_sku_id", "qty", "freight_per_unit_cents",
                                                "payable_reduction_cents", "created_at",
                                                "updated_at"], return_item_rows)
    if payable_rows:
        o.ins("fin_payable", ["id", "tenant_id", "store_id", "payable_no", "supplier_id",
                              "biz_type", "biz_id", "original_amount_cents",
                              "adjusted_amount_cents", "paid_amount_cents", "status",
                              "due_date", "paid_at", "closed_at", "created_at", "updated_at"],
              payable_rows)
        o.ins("fin_payment_order", ["id", "tenant_id", "store_id", "pay_order_no", "payable_id",
                                    "biz_type", "biz_id", "pay_channel", "amount_cents", "status",
                                    "confirmed_by", "confirmed_at", "paid_at", "created_at",
                                    "updated_at"], pay_rows)
        o.ins("fin_payment_txn", ["id", "tenant_id", "store_id", "txn_no", "direction",
                                  "pay_channel", "pay_order_id", "payable_id", "amount_cents",
                                  "operator_id", "occurred_at", "accounting_period", "created_at",
                                  "updated_at"], pay_txn_rows)

    # ---- part transfer orders ----------------------------------------------------
    transfer_plan = plan["part_transfer_statuses"]
    tr_rows, tr_item_rows = [], []
    for idx, status in enumerate(transfer_plan):
        tid = ids.take("part_transfer")
        month = (idx % 12) + 1
        day = 14 + (idx % 10)
        created = T(month, day, 10, 30)
        if tenant == 1001:
            if idx % 3 == 0:
                from_wh, to_wh = 5506, 5504
            elif idx % 3 == 1:
                from_wh, to_wh = 5504, 5505
            else:
                from_wh, to_wh = 5505, 5506
        else:
            from_wh, to_wh = (5551, 5553) if idx % 2 == 0 else (5553, 5551)
        from_store, to_store = wh_store[from_wh], wh_store[to_wh]
        approved_at = created + dt.timedelta(hours=2) if status in ("APPROVED", "SHIPPED", "RECEIVED") else None
        shipped_at = created + dt.timedelta(days=1) if status in ("SHIPPED", "RECEIVED") else None
        received_at = created + dt.timedelta(days=2) if status == "RECEIVED" else None
        cancelled_at = created + dt.timedelta(hours=1) if status == "CANCELLED" else None
        items = []
        total_cost = 0
        for k in range(1 + (idx % 2)):
            sku = wh_skus[from_wh][(idx + k) % len(wh_skus[from_wh])]
            qty = 2 + (idx + k) % 3
            cost = ref_cost[sku]
            shipped_qty = qty if status in ("SHIPPED", "RECEIVED") else 0
            received_qty = qty if status == "RECEIVED" else 0
            items.append(dict(id=ids.take("part_transfer_item"), tenant_id=tenant, store_id=from_store,
                              transfer_order_id=tid, part_sku_id=sku, qty=qty,
                              shipped_qty=shipped_qty, received_qty=received_qty,
                              unit_cost_cents=cost, total_cost_cents=cost * qty,
                              created_at=created, updated_at=created))
            total_cost += cost * qty
            if status in ("SHIPPED", "RECEIVED"):
                consumed_cost = ledger.issue(from_store, from_wh, sku, qty, shipped_at,
                                             "TRANSFER_OUT", "PART_TRANSFER", tid,
                                             f"PTR-2026-{tenant}-{tid}")
            if status == "RECEIVED":
                ledger.add_batch(to_store, to_wh, sku, qty, cost, received_at,
                                 f"B-TR-{tenant}-{tid}-{sku}", source_type="TRANSFER_IN",
                                 source_biz_id=tid, biz_type="PART_TRANSFER", biz_id=tid,
                                 biz_no=f"PTR-2026-{tenant}-{tid}", txn_type="TRANSFER_IN")
        tr_rows.append(dict(id=tid, tenant_id=tenant, store_id=from_store,
                            transfer_no=f"PTR-2026-{tenant}-{idx + 1:03d}", from_store_id=from_store,
                            from_warehouse_id=from_wh, to_store_id=to_store,
                            to_warehouse_id=to_wh, status=status, total_cost_cents=total_cost,
                            approved_at=approved_at, shipped_at=shipped_at,
                            received_at=received_at, cancelled_at=cancelled_at,
                            created_at=created,
                            updated_at=received_at or cancelled_at or shipped_at or created))
        tr_item_rows.extend(items)
        if status == "SHIPPED":
            approval_candidates.append(dict(biz_type="AFTER_TRANSFER", biz_id=tid,
                                            biz_no=f"PTR-2026-{tenant}-{idx + 1:03d}",
                                            store_id=from_store, applicant_id=keeper,
                                            title=f"配件调拨审批 PTR-2026-{tenant}-{idx + 1:03d}",
                                            rule_id=8004 if tenant == 1001 else 8204,
                                            total_steps=1, status="PENDING", current_step=1,
                                            created_at=created, summary_json=None))
    o.ins("aft_part_transfer_order", ["id", "tenant_id", "store_id", "transfer_no",
                                      "from_store_id", "from_warehouse_id", "to_store_id",
                                      "to_warehouse_id", "status", "total_cost_cents",
                                      "approved_at", "shipped_at", "received_at",
                                      "cancelled_at", "created_at", "updated_at"], tr_rows)
    o.ins("aft_part_transfer_order_item", ["id", "tenant_id", "store_id", "transfer_order_id",
                                           "part_sku_id", "qty", "shipped_qty", "received_qty",
                                           "unit_cost_cents", "total_cost_cents", "created_at",
                                           "updated_at"], tr_item_rows)

    # ---- part stocktake orders ---------------------------------------------------
    st_plan = plan["part_stocktake_statuses"]
    st_rows, st_item_rows = [], []
    for idx, status in enumerate(st_plan):
        stid = ids.take("part_stocktake")
        month = (idx % 12) + 1
        day = 22
        created = T(month, day, 16, 0)
        wh = all_whs[idx % len(all_whs)]
        store = wh_store[wh]
        completed_at = created + dt.timedelta(hours=2) if status in ("COMPLETED", "PENDING_APPROVAL") else None
        approved_at = created + dt.timedelta(hours=4) if status == "COMPLETED" else None
        cancelled_at = created + dt.timedelta(hours=1) if status == "CANCELLED" else None
        apr_id = None
        if status == "PENDING_APPROVAL":
            apr_id = ids.take("apr_instance")
            approval_candidates.append(dict(instance_id=apr_id, biz_type="AFTER_STOCKTAKE",
                                            biz_id=stid,
                                            biz_no=f"PST-2026-{tenant}-{idx + 1:03d}",
                                            store_id=store, applicant_id=keeper,
                                            title=f"配件盘点审批 PST-2026-{tenant}-{idx + 1:03d}",
                                            rule_id=8005 if tenant == 1001 else 8205,
                                            total_steps=1, status="PENDING", current_step=1,
                                            created_at=created, summary_json=None))
        skus = wh_skus[wh][: 3 + (idx % 2)]
        items = []
        total_diff_cost = 0
        for k, sku in enumerate(skus):
            book = ledger.bal.get((wh, sku), 0)
            diff = 0
            if status == "COMPLETED" and k == 0 and idx % 2 == 0:
                diff = -1
            elif status == "COMPLETED" and k == 1 and idx % 3 == 0:
                diff = 1
            counted = book + diff if status in ("COMPLETED", "PENDING_APPROVAL", "IN_PROGRESS") else None
            diff_cost = None
            if status == "COMPLETED" and diff != 0:
                diff_cost = ledger.adjust(store, wh, sku, diff, created + dt.timedelta(hours=1),
                                          ref_cost[sku], "PART_STOCKTAKE", stid,
                                          f"PST-2026-{tenant}-{idx + 1:03d}")
                total_diff_cost += diff_cost if diff < 0 else -diff_cost
            items.append(dict(id=ids.take("part_stocktake_item"), tenant_id=tenant, store_id=store,
                              stocktake_id=stid, part_sku_id=sku, book_qty=book,
                              counted_qty=counted, diff_qty=diff if status == "COMPLETED" else None,
                              diff_cost_cents=diff_cost, remark="演示盘点",
                              created_at=created, updated_at=created))
        st_rows.append(dict(id=stid, tenant_id=tenant, store_id=store,
                            stocktake_no=f"PST-2026-{tenant}-{idx + 1:03d}", warehouse_id=wh,
                            scope_type=["FULL", "CATEGORY", "SPOT"][idx % 3],
                            is_blind=(idx % 2 == 0), total_diff_cost_cents=total_diff_cost,
                            approval_instance_id=apr_id, status=status,
                            stocktake_date=D(month, day), completed_at=completed_at,
                            approved_at=approved_at, cancelled_at=cancelled_at,
                            created_at=created, updated_at=approved_at or cancelled_at or completed_at or created))
        st_item_rows.extend(items)
    o.ins("aft_part_stocktake_order", ["id", "tenant_id", "store_id", "stocktake_no",
                                       "warehouse_id", "scope_type", "is_blind",
                                       "total_diff_cost_cents", "approval_instance_id", "status",
                                       "stocktake_date", "completed_at", "approved_at",
                                       "cancelled_at", "created_at", "updated_at"], st_rows)
    o.ins("aft_part_stocktake_item", ["id", "tenant_id", "store_id", "stocktake_id",
                                      "part_sku_id", "book_qty", "counted_qty", "diff_qty",
                                      "diff_cost_cents", "remark", "created_at", "updated_at"],
          st_item_rows)

    # ---- emit ledger batches, txns and stock rows --------------------------------
    o.ins("aft_part_stock_batch", ["id", "tenant_id", "store_id", "warehouse_id", "part_sku_id",
                                   "batch_no", "source_type", "source_biz_id", "initial_qty",
                                   "remaining_qty", "unit_cost_cents", "received_at",
                                   "created_at", "updated_at"], ledger.batches)
    o.ins("aft_part_stock_txn", ["id", "tenant_id", "store_id", "warehouse_id", "part_sku_id",
                                 "batch_id", "txn_type", "direction", "qty", "unit_cost_cents",
                                 "total_cost_cents", "balance_after_qty", "biz_type", "biz_id",
                                 "biz_line_id", "ref_txn_id", "biz_no", "created_at",
                                 "updated_at"], ledger.txns)
    stock_rows = ledger.stock_rows(ids.take("stock_row", 0) if False else ids.cur["stock_row"])
    for r in stock_rows:
        r["id"] = ids.take("stock_row")
    o.ins("aft_part_stock", ["id", "tenant_id", "store_id", "warehouse_id", "part_sku_id",
                             "on_hand_qty", "reserved_qty", "available_qty", "total_cost_cents",
                             "min_safety_qty", "max_safety_qty", "last_outbound_at",
                             "is_frozen", "version", "created_at", "updated_at"], stock_rows)
    return dict(po_rows=po_rows, receipts=receipts_info, payables=payable_rows,
                transfers=tr_rows, stocktakes=st_rows)


def gen_finance_extras(o, cfg, ids, sales_ctx, aft_ctx, parts_ctx, approval_candidates):
    tenant = cfg["tenant"]
    stores = cfg["stores"]
    users = cfg["users"]
    gfinance = users.get("gfinance", users["admin"])
    cashier = users.get("cashier1")

    # ---- accounting periods (full year 2026 for every store) ---------------------
    existing = set()
    if tenant == 1001:
        existing = {(1101, "2026-10"), (1101, "2026-11"), (1101, "2026-12"),
                    (1102, "2026-12"), (1103, "2026-12")}
    else:
        existing = {(1201, "2026-12")}
    period_rows = []
    reopened_store = 1103 if tenant == 1001 else 1202
    for store in stores:
        for m in range(1, 13):
            pm = f"2026-{m:02d}"
            if (store, pm) in existing:
                continue
            pid = ids.take("period")
            if m < 12:
                closed_at = T(m, 28, 18, 0) if m < 12 else T(12, 1, 9, 0)
                if store == reopened_store and m == 10:
                    period_rows.append(dict(
                        id=pid, tenant_id=tenant, store_id=store, period_month=pm,
                        status="REOPENED", closed_by=gfinance, closed_at=T(m, 28, 18, 0),
                        reopened_at=T(m, 29, 10, 0), reopen_reason="核对补充材料后反关账",
                        created_at=T(m, 1, 9, 0), updated_at=T(m, 29, 10, 0)))
                else:
                    period_rows.append(dict(
                        id=pid, tenant_id=tenant, store_id=store, period_month=pm,
                        status="CLOSED", closed_by=gfinance, closed_at=T(m, 28, 18, 0),
                        created_at=T(m, 1, 9, 0), updated_at=T(m, 28, 18, 0)))
            else:
                period_rows.append(dict(
                    id=pid, tenant_id=tenant, store_id=store, period_month=pm,
                    status="OPEN", created_at=T(12, 1, 9, 0), updated_at=T(12, 1, 9, 0)))
    o.ins("fin_accounting_period", ["id", "tenant_id", "store_id", "period_month", "status",
                                    "closed_by", "closed_at", "reopened_at", "reopen_reason",
                                    "created_at", "updated_at"], period_rows)

    # ---- refund orders -----------------------------------------------------------
    refund_rows, refund_txn_rows = [], []
    refund_seq = 0

    def add_refund(store, ar_id, orig_pay_order, biz_type, biz_id, refund_cents, penalty_cents,
                   status, reason, when, approval_needed):
        nonlocal refund_seq
        refund_seq += 1
        rid = ids.take("refund")
        apr_id = None
        if status == "PENDING_APPROVAL":
            apr_id = ids.take("apr_instance")
            approval_candidates.append(dict(instance_id=apr_id, biz_type="SALES_REFUND",
                                            biz_id=rid, biz_no=f"RF-2026-{tenant}-{refund_seq:03d}",
                                            store_id=store, applicant_id=users["sales1"],
                                            title=f"退款审批 RF-2026-{tenant}-{refund_seq:03d}",
                                            rule_id=8011 if tenant == 1001 else 8210,
                                            total_steps=2, status="PENDING", current_step=1,
                                            created_at=when, summary_json=None))
        approved_at = when + dt.timedelta(hours=1) if status in ("APPROVED", "SUCCESS", "PROCESSING") else None
        refunded_at = when + dt.timedelta(hours=3) if status == "SUCCESS" else None
        refund_rows.append(dict(
            id=rid, tenant_id=tenant, store_id=store, refund_no=f"RF-2026-{tenant}-{refund_seq:03d}",
            ar_id=ar_id, orig_pay_order_id=orig_pay_order, approval_instance_id=apr_id,
            refund_cents=refund_cents, penalty_cents=penalty_cents, reason=reason, status=status,
            ext_refund_no=f"EXT-RF-{tenant}-{rid}" if status == "SUCCESS" else None,
            approved_at=approved_at, refunded_at=refunded_at,
            accounting_period=f"2026-{(refunded_at or when).month:02d}",
            created_at=when, biz_type=biz_type, biz_id=biz_id, pay_channel="BANK_TRANSFER",
            created_by=users["sales1"], updated_at=refunded_at or approved_at or when))
        if status == "SUCCESS":
            refund_txn_rows.append(dict(
                id=ids.take("payment_txn"), tenant_id=tenant, store_id=store,
                txn_no=f"TXN-RF-{tenant}-{rid}", direction="OUT", pay_channel="BANK_TRANSFER",
                pay_order_id=orig_pay_order, ar_id=ar_id, amount_cents=refund_cents,
                operator_id=cashier, occurred_at=refunded_at,
                accounting_period=f"2026-{refunded_at.month:02d}", created_at=refunded_at,
                updated_at=refunded_at))

    for spec in sales_ctx["refund_specs"]:
        add_refund(spec["store"], spec["ar_id"], spec["orig_pay_order"], spec["biz_type"],
                   spec["biz_id"], spec["refund_cents"], spec["penalty_cents"], spec["status"],
                   spec["reason"], spec["when"], spec["approval_needed"])
    base_ar = sales_ctx["ar_rows"][0]["id"] if sales_ctx["ar_rows"] else 0
    base_pay = sales_ctx["pay_rows"][0]["id"] if sales_ctx["pay_rows"] else 0
    for st, m in [("APPROVED", 10), ("FAILED", 8), ("REJECTED", 7)]:
        add_refund(stores[0], base_ar, base_pay, "VEHICLE_SALES", 0, 50000 + m * 1000, 0,
                   st, "退款状态演示", T(m, 12, 10, 0), False)
    for rev in aft_ctx["reversals"]:
        if rev["status"] == "COMPLETED" and rev["refund"] > 0:
            add_refund(rev["store"], 0, 0, "WORK_ORDER", rev["wo_id"], rev["refund"], 0,
                       "SUCCESS", "售后反结算退款", rev["when"], False)
        elif rev["status"] == "PENDING" and rev["refund"] > 0:
            add_refund(rev["store"], 0, 0, "WORK_ORDER", rev["wo_id"], rev["refund"], 0,
                       "PENDING_APPROVAL", "售后反结算退款待审批", rev["when"], True)

    if refund_rows:
        o.ins("fin_refund_order", ["id", "tenant_id", "store_id", "refund_no", "ar_id",
                                   "orig_pay_order_id", "approval_instance_id", "refund_cents",
                                   "penalty_cents", "reason", "status", "ext_refund_no",
                                   "approved_at", "refunded_at", "accounting_period",
                                   "created_at", "biz_type", "biz_id", "pay_channel",
                                   "created_by", "updated_at"], refund_rows)
    if refund_txn_rows:
        o.ins("fin_payment_txn", ["id", "tenant_id", "store_id", "txn_no", "direction",
                                  "pay_channel", "pay_order_id", "ar_id", "amount_cents",
                                  "operator_id", "occurred_at", "accounting_period",
                                  "created_at", "updated_at"], refund_txn_rows)

    # ---- extra invoices (input / voided / red-dashed / reissued) -----------------
    inv_rows = []
    delivered_orders = [od for od in sales_ctx["orders"] if od["status"] == "DELIVERED"]
    for i, rc in enumerate(parts_ctx["receipts"][:3]):
        total = rc["payable"]
        amt = total * 100 // 113
        tax = total - amt
        inv_rows.append(dict(
            id=ids.take("invoice"), tenant_id=tenant, store_id=rc["store"],
            biz_type="PART_PURCHASE_RECEIPT", biz_id=rc["id"], invoice_type="VAT_SPECIAL",
            invoice_no=f"INV-IN-{tenant}-{rc['id']}", buyer_name="汽车集团配件中心",
            amount_cents=amt, tax_cents=tax, status="ISSUED", issued_at=rc["when"],
            accounting_period=f"2026-{rc['when'].month:02d}", invoice_direction="INPUT",
            provider="DEMO_TAX", external_invoice_no=f"EXT-IN-{tenant}-{rc['id']}",
            created_at=rc["when"], updated_at=rc["when"]))
    for i, od in enumerate(delivered_orders[:4]):
        oid = od["id"]
        price = od["vehicle_sale_price_cents"]
        amt = price * 100 // 113
        tax = price - amt
        when = od["delivered_at"]
        if i == 0:
            inv_rows.append(dict(
                id=ids.take("invoice"), tenant_id=tenant, store_id=od["store_id"],
                biz_type="VEHICLE_SALES", biz_id=oid, invoice_type="MOTOR_VEHICLE_UNIFIED",
                invoice_no=f"INV-VOID-{tenant}-{oid}", buyer_name="个人客户", amount_cents=amt,
                tax_cents=tax, status="VOIDED", issued_at=when,
                accounting_period=f"2026-{when.month:02d}", invoice_direction="OUTPUT",
                provider="DEMO_TAX", external_invoice_no=f"EXT-VOID-{tenant}-{oid}",
                voided_at=when + dt.timedelta(days=1), action_reason="购方信息有误作废",
                action_period=f"2026-{(when + dt.timedelta(days=1)).month:02d}",
                created_at=when, updated_at=when + dt.timedelta(days=1)))
        elif i in (1, 2):
            red_id = ids.take("invoice")
            inv_rows.append(dict(
                id=red_id, tenant_id=tenant, store_id=od["store_id"], biz_type="VEHICLE_SALES",
                biz_id=oid, invoice_type="MOTOR_VEHICLE_UNIFIED",
                invoice_no=f"INV-RED-{tenant}-{oid}", buyer_name="个人客户", amount_cents=amt,
                tax_cents=tax, status="RED_DASHED", issued_at=when,
                accounting_period=f"2026-{when.month:02d}", invoice_direction="OUTPUT",
                provider="DEMO_TAX", external_invoice_no=f"EXT-RED-{tenant}-{oid}",
                red_dashed_at=when + dt.timedelta(days=2), red_flush_reason="开票金额调整",
                action_period=f"2026-{(when + dt.timedelta(days=2)).month:02d}",
                created_at=when, updated_at=when + dt.timedelta(days=2)))
            inv_rows.append(dict(
                id=ids.take("invoice"), tenant_id=tenant, store_id=od["store_id"],
                biz_type="VEHICLE_SALES", biz_id=oid, invoice_type="MOTOR_VEHICLE_UNIFIED",
                invoice_no=f"INV-RE-{tenant}-{oid}", buyer_name="个人客户", amount_cents=amt,
                tax_cents=tax, status="ISSUED", issued_at=when + dt.timedelta(days=3),
                accounting_period=f"2026-{(when + dt.timedelta(days=3)).month:02d}",
                invoice_direction="OUTPUT", original_invoice_id=red_id, provider="DEMO_TAX",
                external_invoice_no=f"EXT-RE-{tenant}-{oid}",
                created_at=when + dt.timedelta(days=3), updated_at=when + dt.timedelta(days=3)))
    if inv_rows:
        o.ins("fin_invoice_record", ["id", "tenant_id", "store_id", "biz_type", "biz_id",
                                     "invoice_type", "invoice_no", "buyer_name", "amount_cents",
                                     "tax_cents", "status", "issued_at", "accounting_period",
                                     "invoice_direction", "provider", "external_invoice_no",
                                     "voided_at", "action_reason", "action_period",
                                     "red_dashed_at", "red_flush_reason", "original_invoice_id",
                                     "created_at", "updated_at"], inv_rows)

    # ---- reconciliation batches and diffs ---------------------------------------
    if tenant == 1001:
        batch_plan = [
            (1101, "BANK_TRANSFER", 9, 5, "MATCHED"),
            (1101, "AGG_WECHAT", 9, 6, "HAS_DIFF"),
            (1101, "POS", 10, 5, "MATCHED"),
            (1101, "AGG_ALIPAY", 10, 6, "RESOLVED"),
            (1101, "CASH", 11, 5, "MATCHED"),
            (1102, "BANK_TRANSFER", 9, 5, "HAS_DIFF"),
            (1102, "AGG_WECHAT", 10, 5, "MATCHED"),
            (1102, "POS", 11, 5, "RESOLVED"),
            (1103, "BANK_TRANSFER", 9, 5, "HAS_DIFF"),
            (1103, "AGG_WECHAT", 10, 5, "HAS_DIFF"),
            (1103, "CASH", 11, 5, "MATCHED"),
            (1102, "AGG_ALIPAY", 12, 5, "MATCHED"),
        ]
        diff_total = 26
    else:
        batch_plan = [
            (1201, "BANK_TRANSFER", 9, 5, "MATCHED"),
            (1201, "AGG_WECHAT", 10, 5, "HAS_DIFF"),
            (1201, "POS", 11, 5, "RESOLVED"),
            (1202, "BANK_TRANSFER", 9, 5, "HAS_DIFF"),
            (1202, "CASH", 10, 5, "MATCHED"),
        ]
        diff_total = 10
    batch_rows, diff_rows = [], []
    diff_seq = 0
    diff_types = ["CHANNEL_ONLY", "LOCAL_ONLY", "AMOUNT_MISMATCH"]
    handle_actions = ["SUPPLEMENT", "ADJUST", "RESOLVE", "CLOSE"]
    for idx, (store, channel, month, day, status) in enumerate(batch_plan):
        bid = ids.take("recon_batch")
        bill = D(month, day)
        created = T(month, day, 23, 0)
        resolved_at = T(month, day, 23, 30) if status == "RESOLVED" else None
        batch_rows.append(dict(
            id=bid, tenant_id=tenant, store_id=store,
            batch_no=f"RCB-2026-{tenant}-{idx + 1:03d}", pay_channel=channel, bill_date=bill,
            channel_count=10 + idx, channel_amount_cents=(10 + idx) * 500000,
            local_count=10 + idx, local_amount_cents=(10 + idx) * 500000,
            diff_count=0, status=status, resolved_at=resolved_at, created_by=cashier,
            created_at=created, updated_at=resolved_at or created))
        if status in ("HAS_DIFF", "RESOLVED"):
            n = 2 if status == "RESOLVED" else 3
            for k in range(n):
                if diff_seq >= diff_total:
                    break
                diff_seq += 1
                did = ids.take("recon_diff")
                dtp = diff_types[k % 3]
                open_allowed = store in (1103, 1202) and month <= 10 and k == 0 and status == "HAS_DIFF"
                if open_allowed:
                    hs, ha, handled_at, handled_by, remark = "OPEN", None, None, None, None
                else:
                    hs = "CLOSED" if status == "RESOLVED" and k == 1 else "RESOLVED"
                    ha = handle_actions[(idx + k) % len(handle_actions)]
                    handled_at = created + dt.timedelta(hours=1)
                    handled_by = cashier
                    remark = "已核销/调账"
                diff_rows.append(dict(
                    id=did, tenant_id=tenant, store_id=store, batch_id=bid, diff_type=dtp,
                    pay_order_no=f"CH-DIFF-{tenant}-{did}", ext_trade_no=f"EXT-{tenant}-{did}",
                    channel_amount_cents=500000 if dtp != "LOCAL_ONLY" else 0,
                    local_amount_cents=500000 if dtp != "CHANNEL_ONLY" else 0,
                    handle_status=hs, handle_action=ha, handle_remark=remark,
                    handled_by=handled_by, handled_at=handled_at, created_at=created,
                    updated_at=handled_at or created))
    # top up diffs to the planned total
    while diff_seq < diff_total and batch_rows:
        diff_seq += 1
        base_b = batch_rows[diff_seq % len(batch_rows)]
        did = ids.take("recon_diff")
        diff_rows.append(dict(
            id=did, tenant_id=tenant, store_id=base_b["store_id"], batch_id=base_b["id"],
            diff_type=diff_types[diff_seq % 3], pay_order_no=f"CH-DIFF-{tenant}-{did}",
            ext_trade_no=f"EXT-{tenant}-{did}", channel_amount_cents=300000,
            local_amount_cents=300000 if diff_seq % 2 == 0 else 0,
            handle_status="RESOLVED", handle_action=handle_actions[diff_seq % 4],
            handle_remark="补充核销", handled_by=cashier, handled_at=base_b["created_at"],
            created_at=base_b["created_at"], updated_at=base_b["created_at"]))
    for b in batch_rows:
        b["diff_count"] = sum(1 for d in diff_rows if d["batch_id"] == b["id"])
    o.ins("fin_reconciliation_batch", ["id", "tenant_id", "store_id", "batch_no", "pay_channel",
                                       "bill_date", "channel_count", "channel_amount_cents",
                                       "local_count", "local_amount_cents", "diff_count",
                                       "status", "resolved_at", "created_by", "created_at",
                                       "updated_at"], batch_rows)
    if diff_rows:
        o.ins("fin_reconciliation_diff", ["id", "tenant_id", "store_id", "batch_id", "diff_type",
                                          "pay_order_no", "ext_trade_no", "channel_amount_cents",
                                          "local_amount_cents", "handle_status", "handle_action",
                                          "handle_remark", "handled_by", "handled_at",
                                          "created_at", "updated_at"], diff_rows)

    # closed payable example for full status coverage
    o.ins("fin_payable", ["id", "tenant_id", "store_id", "payable_no", "supplier_id", "biz_type",
                          "biz_id", "original_amount_cents", "adjusted_amount_cents",
                          "paid_amount_cents", "status", "due_date", "paid_at", "closed_at",
                          "created_at", "updated_at"],
          [(ids.take("payable"), tenant, stores[0], f"AP-CLOSED-{tenant}", cfg["suppliers"][0],
            "PART_PURCHASE_RECEIPT", 0, 100000, 0, 0, "CLOSED", D(10, 15), None,
            T(10, 20, 10, 0), T(10, 1, 9, 0), T(10, 20, 10, 0))])

    # ---- payment order status coverage (non-1101/1102 so demo flows stay clean) --
    cov_store = 1103 if tenant == 1001 else 1202
    cov_rows = []
    if tenant == 1001:
        # closed offline transfer attempt on existing unpaid AR 9401
        cov_rows.append(dict(id=ids.take("payment_order"), tenant_id=tenant, store_id=1101,
                             pay_order_no=f"PAY-STAT-{tenant}-CLOSED", ar_id=9401,
                             biz_type="VEHICLE_SALES", biz_id=7101, pay_channel="BANK_TRANSFER",
                             amount_cents=16000000, status="CLOSED",
                             voucher_note="线下转账超时关闭", expires_at=T(12, 25, 10, 0),
                             created_at=T(12, 18, 10, 0), updated_at=T(12, 25, 10, 0)))
        cov_specs = [("PENDING_CASHIER_CONFIRM", "BANK_TRANSFER", 1200000, "待出纳复核"),
                     ("PENDING_CASHIER_CONFIRM", "POS", 800000, "待出纳复核"),
                     ("INIT", "AGG_WECHAT", 500000, "支付初始化"),
                     ("PAYING", "AGG_ALIPAY", 600000, "支付中"),
                     ("REJECTED", "BANK_TRANSFER", 900000, "出纳驳回"),
                     ("FAILED", "AGG_WECHAT", 700000, "渠道失败")]
    else:
        cov_specs = [("PENDING_CASHIER_CONFIRM", "BANK_TRANSFER", 1200000, "待出纳复核"),
                     ("INIT", "AGG_WECHAT", 500000, "支付初始化"),
                     ("PAYING", "POS", 600000, "支付中"),
                     ("REJECTED", "BANK_TRANSFER", 900000, "出纳驳回"),
                     ("FAILED", "AGG_WECHAT", 700000, "渠道失败")]
    for i, (st, ch, amt, note) in enumerate(cov_specs):
        m = (i % 10) + 2
        when = T(m, 10 + i, 11, 0)
        cov_rows.append(dict(id=ids.take("payment_order"), tenant_id=tenant, store_id=cov_store,
                             pay_order_no=f"PAY-STAT-{tenant}-{st}-{i}", biz_type="VEHICLE_SALES",
                             biz_id=0, pay_channel=ch, amount_cents=amt, status=st,
                             voucher_note=note, expires_at=when + dt.timedelta(days=2),
                             created_at=when, updated_at=when))
    if cov_rows:
        o.ins("fin_payment_order", ["id", "tenant_id", "store_id", "pay_order_no", "ar_id",
                                    "biz_type", "biz_id", "pay_channel", "amount_cents", "status",
                                    "voucher_note", "expires_at", "created_at", "updated_at"],
              cov_rows)


def gen_crm(o, cfg, ids, sales_ctx, aft_ctx):
    tenant = cfg["tenant"]
    stores = cfg["stores"]
    users = cfg["users"]
    customers = cfg["customers"]
    if tenant == 1001:
        channels = [
            (8105, tenant, 0, 1, "WALK_IN", "自然进店", "WALK_IN", "ACTIVE"),
            (8106, tenant, 0, 1, "REFERRAL", "老客转介绍", "REFERRAL", "ACTIVE"),
            (8107, tenant, 0, 1, "OFFLINE_EVENT", "线下活动", "OFFLINE_EVENT", "INACTIVE"),
        ]
        campaigns = [
            (8202, tenant, 1101, "CAMP-2026-03-SPRING", "三月春季团购会", 8101, T(3, 1), T(3, 31), 4000000, 1500000, "INACTIVE"),
            (8203, tenant, 1102, "CAMP-2026-06-618", "六月年中冲量", 8102, T(6, 1), T(6, 30), 6000000, 2400000, "INACTIVE"),
            (8204, tenant, 1101, "CAMP-2026-10-NATIONAL", "十月国庆购车节", 8103, T(10, 1), T(10, 31), 8000000, 3200000, "ACTIVE"),
        ]
        care_rules = [
            (8506, tenant, 0, None, "ALL", "FIRST_MAINTENANCE", 3, 5000, 15, '["SMS","WECOM_EXTERNAL"]', "CARE_FIRST_MAINT", 7, "ACTIVE"),
            (8507, tenant, 0, None, "EV", "REGULAR_MAINTENANCE", 12, 15000, 15, '["SMS"]', "CARE_REGULAR_MAINT", 7, "ACTIVE"),
            (8508, tenant, 0, None, "ALL", "BIRTHDAY_CARE", None, None, 0, '["WECHAT_TEMPLATE"]', "CARE_BIRTHDAY", 30, "INACTIVE"),
        ]
        lead_count, fu_count, task_count, appt_count, touch_count = 12, 20, 12, 9, 90
    else:
        channels = [
            (8151, tenant, 0, 1, "ONLINE_MEDIA", "线上垂媒", "ONLINE_MEDIA", "ACTIVE"),
            (8152, tenant, 0, 1, "SHORT_VIDEO", "短视频", "SHORT_VIDEO", "ACTIVE"),
            (8153, tenant, 8151, 2, "DCD", "懂车帝", "ONLINE_MEDIA", "ACTIVE"),
        ]
        campaigns = [
            (8251, tenant, 1201, "B-CAMP-2026-05", "五月滨海车展", 8152, T(5, 1), T(5, 31), 3000000, 1100000, "INACTIVE"),
            (8252, tenant, 1201, "B-CAMP-2026-09", "九月北方购车季", 8153, T(9, 1), T(9, 30), 5000000, 2000000, "INACTIVE"),
            (8253, tenant, 1202, "B-CAMP-2026-12", "十二月年终冲量", 8153, T(12, 1), T(12, 31), 6000000, 1800000, "ACTIVE"),
        ]
        care_rules = [
            (8551, tenant, 0, None, "ALL", "FIRST_MAINTENANCE", 3, 5000, 15, '["SMS"]', "CARE_FIRST_MAINT", 7, "ACTIVE"),
            (8552, tenant, 0, None, "ALL", "DELIVERY_FOLLOW_UP", None, None, 0, '["SMS"]', "CARE_DELIVERY_FOLLOW", 7, "ACTIVE"),
            (8553, tenant, 0, None, "ALL", "BIRTHDAY_CARE", None, None, 0, '["SMS"]', "CARE_BIRTHDAY", 30, "INACTIVE"),
        ]
        lead_count, fu_count, task_count, appt_count, touch_count = 10, 12, 8, 4, 45

    o.ins("crm_channel", ["id", "tenant_id", "parent_id", "channel_level", "channel_code",
                          "channel_name", "channel_type", "status", "created_at", "updated_at"],
          [(cid, t, pid, lvl, code, name, typ, st, T(1, 6), T(1, 6)) for cid, t, pid, lvl, code, name, typ, st in channels])
    o.ins("crm_campaign", ["id", "tenant_id", "store_id", "campaign_code", "campaign_name",
                           "channel_id", "start_at", "end_at", "budget_cents", "actual_cost_cents",
                           "status", "created_at", "updated_at"],
          [(cid, t, st, code, name, ch, s, e, budget, cost, status, T(1, 6), T(1, 6))
           for cid, t, st, code, name, ch, s, e, budget, cost, status in campaigns])
    o.ins("crm_care_rule", ["id", "tenant_id", "store_id", "brand_id", "fuel_type", "care_type",
                            "trigger_months", "trigger_km", "advance_days", "auto_touch_channels_json",
                            "msg_template_code", "freq_limit_days", "status", "created_at",
                            "updated_at"],
          [(rid, t, st, brand, fuel, ctype, tm, tk, adv, chs, tpl, freq, status, T(1, 6), T(1, 6))
           for rid, t, st, brand, fuel, ctype, tm, tk, adv, chs, tpl, freq, status in care_rules])

    # leads
    lead_statuses = ["NEW", "FOLLOWING", "TEST_DRIVEN", "ORDERED", "LOST"]
    lead_rows, fu_rows = [], []
    lead_ids = []
    lead_customers = [c for c in customers if c not in (6001, 6101) and not (tenant == 1001 and c == 6002)]
    channel_ids = [c[0] for c in channels]
    campaign_ids = [c[0] for c in campaigns]
    for i in range(lead_count):
        lid = ids.take("lead")
        lead_ids.append(lid)
        month = (i % 12) + 1
        day = 8 + (i % 16)
        created = T(month, day, 9, 0)
        status = lead_statuses[i % len(lead_statuses)]
        cust = lead_customers[i % len(lead_customers)]
        lead_rows.append(dict(
            id=lid, tenant_id=tenant, store_id=stores[i % len(stores)], lead_no=f"LEAD-2026-{tenant}-{i + 1:03d}",
            customer_id=cust, customer_name=f"客户{cust}", mobile=f"139{tenant % 1000:03d}{i:05d}",
            channel_id=channel_ids[i % len(channel_ids)],
            campaign_id=campaign_ids[i % len(campaign_ids)],
            intention_level=["H", "A", "B", "C"][i % 4], owner_user_id=users["sales1"],
            status=status, is_group_duplicate=(i % 9 == 0),
            first_followed_at=created + dt.timedelta(days=1) if status != "NEW" else None,
            last_followed_at=created + dt.timedelta(days=2) if status != "NEW" else None,
            converted_at=created + dt.timedelta(days=5) if status == "ORDERED" else None,
            lost_at=created + dt.timedelta(days=4) if status == "LOST" else None,
            lost_reason="预算不匹配" if status == "LOST" else None,
            created_at=created, updated_at=created))
    o.ins("crm_lead", ["id", "tenant_id", "store_id", "lead_no", "customer_id", "customer_name",
                       "mobile", "channel_id", "campaign_id", "intention_level", "owner_user_id",
                       "status", "is_group_duplicate", "first_followed_at", "last_followed_at",
                       "converted_at", "lost_at", "lost_reason", "created_at", "updated_at"],
          lead_rows)
    for i in range(fu_count):
        lid = lead_ids[i % len(lead_ids)]
        created = T((i % 12) + 1, 10 + (i % 12), 14, 0)
        fu_rows.append(dict(id=ids.take("follow_up"), tenant_id=tenant,
                            store_id=stores[i % len(stores)], lead_id=lid,
                            operator_id=users["sales1"],
                            follow_type=["PHONE", "WECOM", "VISIT", "TEST_DRIVE"][i % 4],
                            content="客户回访与需求确认", created_at=created, updated_at=created))
    o.ins("crm_lead_follow_up", ["id", "tenant_id", "store_id", "lead_id", "operator_id",
                                 "follow_type", "content", "created_at", "updated_at"], fu_rows)

    # care tasks + appointments + touch logs
    pool = veh_pool(cfg)
    task_statuses = ["PENDING", "CONTACTED", "APPOINTED", "COMPLETED", "CLOSED", "SKIPPED"]
    task_rows, appt_rows, touch_rows = [], [], []
    appt_ids = []
    for i in range(task_count):
        tid = ids.take("care_task")
        month = (i % 12) + 1
        day = 12 + (i % 10)
        created = T(month, day, 9, 0)
        cust, cv, vin, plate = pool[(i + 2) % len(pool)]
        status = task_statuses[i % len(task_statuses)]
        due = D(month, min(day + 5, 28))
        task_rows.append(dict(
            id=tid, tenant_id=tenant, store_id=stores[i % len(stores)],
            task_no=f"CT-2026-{tenant}-{i + 1:03d}", care_type="SERVICE_FOLLOW_UP",
            cycle_key=f"SERVICE_3D-{tenant}-{month:02d}{day:02d}-{i}", customer_id=cust,
            customer_vehicle_id=cv, vin=vin, due_date=due, assignee_user_id=users["sa1"],
            status=status, follow_result="已完成" if status == "COMPLETED" else None,
            completed_at=created + dt.timedelta(days=1) if status == "COMPLETED" else None,
            closed_at=created + dt.timedelta(days=1) if status in ("CLOSED", "SKIPPED") else None,
            created_at=created, updated_at=created))
    o.ins("crm_care_task", ["id", "tenant_id", "store_id", "task_no", "care_type", "cycle_key",
                            "customer_id", "customer_vehicle_id", "vin", "due_date",
                            "assignee_user_id", "status", "follow_result", "completed_at",
                            "closed_at", "created_at", "updated_at"], task_rows)

    appt_statuses = ["CONFIRMED", "ARRIVED", "CANCELLED", "NO_SHOW"]
    for i in range(appt_count):
        aid = ids.take("appt")
        appt_ids.append(aid)
        month = (i % 12) + 1
        day = 16 + (i % 8)
        when = T(month, day, 10, 0)
        cust, cv, vin, plate = pool[(i + 4) % len(pool)]
        status = appt_statuses[i % len(appt_statuses)]
        appt_rows.append(dict(
            id=aid, tenant_id=tenant, store_id=stores[i % len(stores)],
            appt_no=f"APPT-2026-{tenant}-{i + 1:03d}", customer_id=cust,
            customer_vehicle_id=cv, vin=vin, plate_no=plate, service_advisor_id=users["sa1"],
            appointed_at=when, service_type=["MAINTENANCE", "REPAIR", "INSURANCE"][i % 3],
            remark="演示预约", status=status,
            arrived_at=when if status == "ARRIVED" else None,
            cancelled_at=when - dt.timedelta(days=1) if status == "CANCELLED" else None,
            created_at=when - dt.timedelta(days=2), updated_at=when))
    o.ins("crm_service_appointment", ["id", "tenant_id", "store_id", "appt_no", "customer_id",
                                      "customer_vehicle_id", "vin", "plate_no",
                                      "service_advisor_id", "appointed_at", "service_type",
                                      "remark", "status", "arrived_at", "cancelled_at",
                                      "created_at", "updated_at"], appt_rows)

    touch_statuses = ["QUEUED", "SENT", "DELIVERED", "FAILED", "BLOCKED_DND", "BLOCKED_FREQ"]
    touch_customers = [c for c in customers if c not in (6001, 6101)]
    for i in range(touch_count):
        month = (i % 12) + 1
        day = 3 + (i % 20)
        when = T(month, day, 10, 0) if month < 12 else T(12, min(day, 5), 10, 0)
        cust = touch_customers[i % len(touch_customers)]
        status = touch_statuses[i % len(touch_statuses)]
        touch_rows.append(dict(
            id=ids.take("touch"), tenant_id=tenant, store_id=stores[i % len(stores)],
            care_task_id=None, customer_id=cust, channel=["SMS", "WECOM_EXTERNAL", "WECHAT_TEMPLATE"][i % 3],
            template_code="CARE_SERVICE_FOLLOW", content_summary="保养提醒/关怀触达",
            send_status=status,
            ext_msg_id=f"EXT-MSG-{tenant}-{i}" if status in ("SENT", "DELIVERED") else None,
            fail_reason={"BLOCKED_DND": "命中免打扰", "BLOCKED_FREQ": "命中频控", "FAILED": "通道失败"}.get(status),
            sent_at=when if status in ("SENT", "DELIVERED") else None,
            created_at=when, updated_at=when))
    o.ins("crm_touch_log", ["id", "tenant_id", "store_id", "care_task_id", "customer_id",
                            "channel", "template_code", "content_summary", "send_status",
                            "ext_msg_id", "fail_reason", "sent_at", "created_at", "updated_at"],
          touch_rows)

    # processed events (deliveries + closed work orders)
    proc_rows = []
    for d in sales_ctx["deliveries"][:4]:
        proc_rows.append(dict(id=ids.take("processed"), tenant_id=tenant, store_id=d["store_id"],
                              event_type="VehicleDeliveredEvent",
                              biz_key=f"VEHICLE_DELIVERED:{d['id']}", processed_at=d["delivered_at"]))
    for w in aft_ctx["wos"]:
        if w["status"] == "CLOSED":
            proc_rows.append(dict(id=ids.take("processed"), tenant_id=tenant, store_id=w["store"],
                                  event_type="WorkOrderClosedEvent",
                                  biz_key=f"WORK_ORDER_CLOSED:{w['id']}",
                                  processed_at=w["created"] + dt.timedelta(hours=5)))
    o.ins("crm_processed_event", ["id", "tenant_id", "store_id", "event_type", "biz_key",
                                  "processed_at"], proc_rows)


def gen_approvals(o, cfg, ids, candidates, sales_ctx):
    tenant = cfg["tenant"]
    users = cfg["users"]
    roles = cfg["roles"]
    stores = cfg["stores"]
    # additional candidates from vehicle purchase/transfer/special delivery/period reopen
    extra = []
    for po in sales_ctx["po_rows"]:
        if po["status"] == "PENDING_APPROVAL":
            extra.append(dict(biz_type="VEH_PURCHASE", biz_id=po["id"], biz_no=po["po_no"],
                              store_id=po["store_id"], applicant_id=users["admin"],
                              title=f"整车采购审批 {po['po_no']}",
                              rule_id=8009 if tenant == 1001 else 8209, total_steps=2,
                              status="PENDING", current_step=1, created_at=po["created_at"],
                              summary_json=None))
        elif po["status"] in ("COMPLETED", "PARTIAL_RECEIVED") and po["id"] % 3 == 0:
            extra.append(dict(biz_type="VEH_PURCHASE", biz_id=po["id"], biz_no=po["po_no"],
                              store_id=po["store_id"], applicant_id=users["admin"],
                              title=f"整车采购审批 {po['po_no']}",
                              rule_id=8009 if tenant == 1001 else 8209, total_steps=2,
                              status="APPROVED", current_step=2, created_at=po["created_at"],
                              summary_json=None))
    for tr in sales_ctx["transfer_rows"]:
        if tr["status"] == "PENDING_APPROVAL":
            extra.append(dict(biz_type="VEH_TRANSFER", biz_id=tr["id"], biz_no=tr["transfer_no"],
                              store_id=tr["store_id"], applicant_id=users["admin"],
                              title=f"整车调拨审批 {tr['transfer_no']}",
                              rule_id=8010 if tenant == 1001 else 8209, total_steps=1,
                              status="PENDING", current_step=1, created_at=tr["created_at"],
                              summary_json=None))
        elif tr["status"] == "RECEIVED" and tr["id"] % 2 == 0:
            extra.append(dict(biz_type="VEH_TRANSFER", biz_id=tr["id"], biz_no=tr["transfer_no"],
                              store_id=tr["store_id"], applicant_id=users["admin"],
                              title=f"整车调拨审批 {tr['transfer_no']}",
                              rule_id=8010 if tenant == 1001 else 8209, total_steps=1,
                              status="APPROVED", current_step=1, created_at=tr["created_at"],
                              summary_json=None))
    # historical approved special delivery + period reopen
    delivered = [od for od in sales_ctx["orders"] if od["status"] == "DELIVERED"]
    if delivered:
        od = delivered[0]
        extra.append(dict(biz_type="SPECIAL_DELIVERY", biz_id=od["id"], biz_no=od["order_no"],
                          store_id=od["store_id"], applicant_id=users["sales1"],
                          title=f"交车特批 {od['order_no']}",
                          rule_id=8001 if tenant == 1001 else 8201, total_steps=2,
                          status="APPROVED", current_step=2,
                          created_at=od["created_at"] + dt.timedelta(days=4),
                          summary_json={"exception_types": ["CERT_DEFERRED"]}))
    extra.append(dict(biz_type="PERIOD_REOPEN", biz_id=0, biz_no="2026-10",
                      store_id=1103 if tenant == 1001 else 1202, applicant_id=users["gfinance"],
                      title="反关账审批 2026-10", rule_id=8003 if tenant == 1001 else 8203,
                      total_steps=1, status="APPROVED", current_step=1,
                      created_at=T(10, 29, 9, 0), summary_json=None))

    # rejected / cancelled historical instances for full status coverage
    extra.append(dict(biz_type="PART_PURCHASE", biz_id=0, biz_no=f"APO-REJ-{tenant}",
                      store_id=stores[0], applicant_id=users["admin"],
                      title="配件采购审批（已驳回）", rule_id=8007 if tenant == 1001 else 8207,
                      total_steps=1, status="REJECTED", current_step=1,
                      created_at=T(6, 18, 9, 0), summary_json=None))
    extra.append(dict(biz_type="VEH_TRANSFER", biz_id=0, biz_no=f"VTR-REJ-{tenant}",
                      store_id=stores[0], applicant_id=users["admin"],
                      title="整车调拨审批（已驳回）", rule_id=8010 if tenant == 1001 else 8209,
                      total_steps=1, status="REJECTED", current_step=1,
                      created_at=T(7, 18, 9, 0), summary_json=None))
    extra.append(dict(biz_type="SALES_REFUND", biz_id=0, biz_no=f"RF-CAN-{tenant}",
                      store_id=stores[0], applicant_id=users["sales1"],
                      title="退款审批（已撤回）", rule_id=8011 if tenant == 1001 else 8210,
                      total_steps=2, status="CANCELLED", current_step=1,
                      created_at=T(8, 18, 9, 0), summary_json=None))
    extra.append(dict(biz_type="SPECIAL_DELIVERY", biz_id=0, biz_no=f"SP-CAN-{tenant}",
                      store_id=stores[0], applicant_id=users["sales1"],
                      title="交车特批（已撤回）", rule_id=8001 if tenant == 1001 else 8201,
                      total_steps=2, status="CANCELLED", current_step=1,
                      created_at=T(9, 18, 9, 0), summary_json=None))
    all_candidates = list(candidates) + extra
    role_seq = {
        "PART_PURCHASE": [roles["aftmgr"], roles["gfin"]],
        "VEH_PURCHASE": [roles["gm"], roles["gfin"]],
        "VEH_TRANSFER": [roles["gm"]],
        "AFTER_TRANSFER": [roles["aftmgr"]],
        "AFTER_STOCKTAKE": [roles["aftmgr"]],
        "AFTER_REVERSAL": [roles["aftmgr"], roles["store_fin"]],
        "SALES_REFUND": [roles["gm"], roles["store_fin"]],
        "SPECIAL_DELIVERY": [roles["gm"], roles["store_fin"]],
        "HR_PERFORMANCE": [roles["gm"]],
        "PERIOD_REOPEN": [roles["gfin"]],
    }
    inst_rows, task_rows = [], []
    for idx, c in enumerate(all_candidates):
        iid = c.get("instance_id") or ids.take("apr_instance")
        created = c["created_at"]
        steps = c.get("total_steps", 1) or 1
        status = c["status"]
        current_step = c.get("current_step", steps if status != "PENDING" else 1)
        finished_at = created + dt.timedelta(hours=2) if status in ("APPROVED", "REJECTED", "CANCELLED") else None
        cancel_reason = {"REJECTED": "资料不完整，驳回", "CANCELLED": "业务撤回"}.get(status)
        cancelled_by = users["gm"] if status in ("REJECTED", "CANCELLED") else None
        inst_rows.append(dict(
            id=iid, tenant_id=tenant, store_id=c["store_id"], biz_type=c["biz_type"],
            biz_id=c["biz_id"], biz_no=c.get("biz_no"), rule_id=c.get("rule_id"),
            applicant_id=c.get("applicant_id", users["admin"]), title=c["title"],
            summary_json=c.get("summary_json"), current_step=current_step, total_steps=steps,
            status=status, finished_at=finished_at, created_at=created,
            updated_at=finished_at or created, cancel_reason=cancel_reason,
            cancelled_by=cancelled_by))
        role_list = role_seq.get(c["biz_type"], [roles["gm"]])
        for step in range(1, steps + 1):
            role_id = role_list[min(step - 1, len(role_list) - 1)]
            action = "PENDING"
            acted_at = None
            comment = None
            if status == "PENDING":
                if step < current_step:
                    action, acted_at, comment = "APPROVE", created + dt.timedelta(hours=step), "同意"
                elif step == current_step:
                    action = "PENDING"
                else:
                    continue
            elif status == "APPROVED":
                action = "APPROVE"
                acted_at = created + dt.timedelta(hours=step)
                comment = "同意"
                if idx % 13 == 0 and step == 1:
                    action = "TRANSFER"
                    comment = "转交处理"
            elif status == "REJECTED":
                if step < steps:
                    action, acted_at, comment = "APPROVE", created + dt.timedelta(hours=step), "同意"
                else:
                    action, acted_at, comment = "REJECT", created + dt.timedelta(hours=step), "驳回"
            elif status == "CANCELLED":
                if step == 1:
                    action, acted_at, comment = "PENDING", created + dt.timedelta(minutes=10), "业务撤回"
                else:
                    continue
            task_rows.append(dict(
                id=ids.take("apr_task"), tenant_id=tenant, store_id=c["store_id"],
                instance_id=iid, step_no=step, assignee_role_id=role_id,
                assignee_user_id=None, action=action, comment=comment, acted_at=acted_at,
                created_at=created, updated_at=acted_at or created))
    o.ins("apr_instance", ["id", "tenant_id", "store_id", "biz_type", "biz_id", "biz_no",
                           "rule_id", "applicant_id", "title", "summary_json", "current_step",
                           "total_steps", "status", "finished_at", "created_at", "updated_at",
                           "cancel_reason", "cancelled_by"], inst_rows)
    o.ins("apr_task", ["id", "tenant_id", "store_id", "instance_id", "step_no",
                       "assignee_role_id", "assignee_user_id", "action", "comment", "acted_at",
                       "created_at", "updated_at"], task_rows)


def gen_hr(o, cfg, ids, approval_candidates):
    tenant = cfg["tenant"]
    stores = cfg["stores"]
    users = cfg["users"]
    if tenant == 1001:
        depts = [
            (20008, tenant, 1103, 0, "/20008", "A3_SHOWROOM", "A3 展厅销售部", None, "D-20008", 1, "ACTIVE"),
            (20009, tenant, 1103, 0, "/20009", "A3_AFTERSALES", "A3 售后车间", None, "D-20009", 2, "ACTIVE"),
            (20010, tenant, 1103, 0, "/20010", "A3_ADMIN", "A3 综合管理部", None, "D-20010", 3, "INACTIVE"),
        ]
        employees = [
            (5111, tenant, 1103, 20008, None, "EMP-A3-001", "A3 展厅销售", "138****3001", None, "销售顾问", "PROBATION", D(10, 8), None, "U-A3-SALES"),
            (5112, tenant, 1103, 20009, 3034, "EMP-A3-002", "A3 服务顾问", "138****3002", None, "服务顾问", "ACTIVE", D(1, 10), None, "U-A3-SA"),
            (5113, tenant, 1103, 20009, 3033, "EMP-A3-003", "A3 库管", "138****3003", None, "配件库管", "ACTIVE", D(1, 10), None, "U-A3-KEEPER"),
            (5114, tenant, 1103, 20010, 3035, "EMP-A3-004", "A3 出纳", "138****3004", None, "出纳", "ACTIVE", D(1, 10), None, "U-A3-CASHIER"),
            (5115, tenant, 1102, 20007, 3036, "EMP-A2-002", "A2 销售顾问", "138****3005", None, "销售顾问", "ACTIVE", D(1, 10), None, "U-A2-SALES"),
            (5116, tenant, 1101, 20003, 3032, "EMP-A1-007", "离职销售", "138****3006", None, "销售顾问", "RESIGNED", D(1, 15), D(6, 30), "U-A1-RESIGNED"),
        ]
        emp_meta = {
            5101: (1101, 20003), 5102: (1101, 20004), 5103: (1101, 20003), 5104: (1101, 20006),
            5105: (1101, 20003), 5106: (1101, 20003), 5107: (1102, 20007), 5201: (1101, 20001),
            5111: (1103, 20008), 5112: (1103, 20009), 5113: (1103, 20009), 5114: (1103, 20010),
            5115: (1102, 20007), 5116: (1101, 20003),
        }
        att_emps = [5101, 5102, 5103, 5104, 5105, 5106, 5107, 5111, 5112, 5113]
        att_months = list(range(1, 13))
        locks = [
            (31501, tenant, 1101, "2026-09", "LOCKED", 3021, T(9, 30, 18, 0)),
            (31502, tenant, 1101, "2026-10", "LOCKED", 3021, T(10, 31, 18, 0)),
            (31503, tenant, 1102, "2026-09", "LOCKED", 3021, T(9, 30, 18, 0)),
            (31504, tenant, 1102, "2026-10", "LOCKED", 3021, T(10, 31, 18, 0)),
            (31505, tenant, 1103, "2026-09", "LOCKED", 3021, T(9, 30, 18, 0)),
            (31506, tenant, 1103, "2026-10", "LOCKED", 3021, T(10, 31, 18, 0)),
            (31507, tenant, 1101, "2026-12", "OPEN", None, None),
        ]
        perf_plans = [
            (24003, tenant, 1101, None, None, "PLAN-A1-SALES-Q", "A1 销售顾问季度绩效", "QUARTERLY", True,
             '[{"grade":"S","min":95},{"grade":"A","min":85},{"grade":"B","min":75},{"grade":"C","min":60},{"grade":"D","min":0}]',
             "ACTIVE", 3021),
            (24004, tenant, 1103, None, None, "PLAN-A3-AFT-M", "A3 售后月度绩效", "MONTHLY", True,
             '[{"grade":"S","min":95},{"grade":"A","min":85},{"grade":"B","min":75},{"grade":"C","min":60},{"grade":"D","min":0}]',
             "ACTIVE", 3021),
            (24005, tenant, 0, None, None, "PLAN-GROUP-OLD", "集团停用方案", "MONTHLY", False,
             '[{"grade":"S","min":95},{"grade":"A","min":85},{"grade":"B","min":75},{"grade":"C","min":60},{"grade":"D","min":0}]',
             "INACTIVE", 3021),
        ]
        plan_items = []
        pi_id = 24301
        for plan_id, store_id in [(24003, 1101), (24004, 1103), (24005, 0)]:
            for code, name, src, mode, direction, weight, target, cap, ded, order in [
                ("SALES_DELIVERED_COUNT", "交车台数", "BIZ_AUTO", "WEIGHTED", "POSITIVE", 60.00, 10.0, 120.00, None, 1),
                ("ATTENDANCE_RATE", "考勤出勤率", "ATTENDANCE_AUTO", "WEIGHTED", "POSITIVE", 20.00, 100.0, 100.00, None, 2),
                ("MANAGER_REVIEW", "主管评分", "MANUAL", "WEIGHTED", "POSITIVE", 20.00, 100.0, 100.00, None, 3),
                ("ATTENDANCE_LATE", "迟到扣分", "ATTENDANCE_AUTO", "DEDUCTION", "NEGATIVE", 0.00, 0.0, 0.00, '{"per_unit":2,"cap":20}', 4),
            ]:
                plan_items.append(dict(id=pi_id, tenant_id=tenant, store_id=store_id, plan_id=plan_id,
                                       item_code=code, item_name=name, source_type=src,
                                       scoring_mode=mode, direction=direction, weight=weight,
                                       default_target=target, cap_score=cap,
                                       deduction_rule_json=ded, sort_order=order,
                                       created_at=T(1, 6), updated_at=T(1, 6)))
                pi_id += 1
        review_specs = [
            ("2026-01", "CONFIRMED"), ("2026-02", "CONFIRMED"), ("2026-03", "CONFIRMED"),
            ("2026-04", "CONFIRMED"), ("2026-05", "CONFIRMED"), ("2026-06", "CONFIRMED"),
            ("2026-07", "CONFIRMED"), ("2026-08", "CONFIRMED"), ("2026-09", "SELF_EVAL"),
            ("2026-10", "PENDING_APPROVAL"), ("2026-11", "MANAGER_EVAL"), ("2026-12", "DRAFT"),
        ]
        review_emps = [5101, 5102, 5112, 5115]
    else:
        depts = [
            (20101, tenant, 0, 0, "/20101", "B_GROUP_HR", "集团人力资源部", None, "D-B-HR", 1, "ACTIVE"),
            (20102, tenant, 1201, 0, "/20102", "B1_SHOWROOM", "B1 展厅销售部", None, "D-B1-SALES", 1, "ACTIVE"),
            (20103, tenant, 1201, 0, "/20103", "B1_AFTERSALES", "B1 售后车间", None, "D-B1-AFT", 2, "ACTIVE"),
            (20104, tenant, 1202, 0, "/20104", "B2_ADMIN", "B2 综合管理部", None, "D-B2-ADMIN", 1, "ACTIVE"),
        ]
        employees = [
            (5211, tenant, 1201, 20102, 3004, "EMP-B1-001", "赵销售", "138****4001", None, "销售顾问", "ACTIVE", D(1, 10), None, "U-B1-SALES"),
            (5212, tenant, 1201, 20102, 3110, "EMP-B1-002", "蒋经理", "138****4002", None, "展厅经理", "ACTIVE", D(1, 10), None, "U-B1-MGR"),
            (5213, tenant, 1201, 20103, 3105, "EMP-B1-003", "郑顾问", "138****4003", None, "服务顾问", "ACTIVE", D(1, 10), None, "U-B1-SA"),
            (5214, tenant, 1201, 20103, 3106, "EMP-B1-004", "冯技师", "138****4004", None, "维修技师", "ACTIVE", D(1, 10), None, "U-B1-TECH"),
            (5215, tenant, 1201, 20103, 3108, "EMP-B1-005", "褚库管", "138****4005", None, "配件库管", "ACTIVE", D(1, 10), None, "U-B1-KEEPER"),
            (5216, tenant, 1201, 20104, 3102, "EMP-B1-006", "孙出纳", "138****4006", None, "出纳", "ACTIVE", D(1, 10), None, "U-B1-CASHIER"),
            (5217, tenant, 1201, 20101, 3111, "EMP-B-G-001", "沈人事", "138****4007", None, "集团人事主管", "ACTIVE", D(1, 10), None, "U-B-HR"),
            (5218, tenant, 1202, 20104, 3113, "EMP-B2-001", "杨库管", "138****4008", None, "库管", "PROBATION", D(10, 8), None, "U-B2-KEEPER"),
        ]
        emp_meta = {
            5211: (1201, 20102), 5212: (1201, 20102), 5213: (1201, 20103), 5214: (1201, 20103),
            5215: (1201, 20103), 5216: (1201, 20104), 5217: (1201, 20101), 5218: (1202, 20104),
        }
        att_emps = [5211, 5212, 5213, 5214, 5215, 5216, 5217, 5218]
        att_months = [1, 3, 5, 7, 9]
        locks = [(32501 + i, tenant, st, f"2026-{m:02d}", "LOCKED", 3111, T(m, 28, 18, 0))
                 for i, (st, m) in enumerate([(1201, 1), (1201, 2), (1201, 3), (1201, 4), (1201, 5), (1201, 6),
                                              (1202, 1), (1202, 2), (1202, 3), (1202, 4), (1202, 5), (1202, 6)])]
        perf_plans = [
            (24501, tenant, 1201, None, None, "B-PLAN-SALES-M", "B1 销售月度绩效", "MONTHLY", True,
             '[{"grade":"S","min":95},{"grade":"A","min":85},{"grade":"B","min":75},{"grade":"C","min":60},{"grade":"D","min":0}]',
             "ACTIVE", 3111),
            (24502, tenant, 0, None, None, "B-PLAN-GROUP-OLD", "B 集团停用方案", "QUARTERLY", False,
             '[{"grade":"S","min":95},{"grade":"A","min":85},{"grade":"B","min":75},{"grade":"C","min":60},{"grade":"D","min":0}]',
             "INACTIVE", 3111),
        ]
        plan_items = []
        pi_id = 24601
        for plan_id, store_id in [(24501, 1201), (24502, 0)]:
            for code, name, src, mode, direction, weight, target, cap, ded, order in [
                ("SALES_DELIVERED_COUNT", "交车台数", "BIZ_AUTO", "WEIGHTED", "POSITIVE", 60.00, 10.0, 120.00, None, 1),
                ("ATTENDANCE_RATE", "考勤出勤率", "ATTENDANCE_AUTO", "WEIGHTED", "POSITIVE", 40.00, 100.0, 100.00, None, 2),
            ]:
                plan_items.append(dict(id=pi_id, tenant_id=tenant, store_id=store_id, plan_id=plan_id,
                                       item_code=code, item_name=name, source_type=src,
                                       scoring_mode=mode, direction=direction, weight=weight,
                                       default_target=target, cap_score=cap,
                                       deduction_rule_json=ded, sort_order=order,
                                       created_at=T(1, 6), updated_at=T(1, 6)))
                pi_id += 1
        review_specs = [("2026-09", "CONFIRMED"), ("2026-11", "PENDING_APPROVAL"), ("2026-12", "DRAFT")]
        review_emps = [5211, 5213, 5214]

    o.ins("hr_department", ["id", "tenant_id", "store_id", "parent_id", "tree_path", "dept_code",
                            "dept_name", "manager_employee_id", "ext_dept_id", "sort_order",
                            "status", "created_at", "updated_at"],
          [(d[0], d[1], d[2], d[3], d[4], d[5], d[6], d[7], d[8], d[9], d[10], T(1, 6), T(1, 6))
           for d in depts])
    o.ins("hr_employee", ["id", "tenant_id", "store_id", "department_id", "user_id", "employee_no",
                          "employee_name", "mobile_masked", "mobile_encrypted", "job_title",
                          "employment_status", "hire_date", "resign_date", "ext_user_id",
                          "created_at", "updated_at"],
          [(e[0], e[1], e[2], e[3], e[4], e[5], e[6], e[7], e[8], e[9], e[10], e[11], e[12], e[13],
            T(1, 6), T(1, 6)) for e in employees])

    att_statuses = ["NORMAL", "LATE", "EARLY_LEAVE", "MISSING_CARD", "ABSENT", "LEAVE",
                    "BUSINESS_TRIP", "REST"]
    sources = ["DINGTALK", "WECOM", "MANUAL", "IMPORT"]
    att_rows = []
    seq = 0
    for emp in att_emps:
        st, dept = emp_meta[emp]
        for m in att_months:
            for day in (15, 16, 17):
                seq += 1
                status = att_statuses[seq % len(att_statuses)]
                source = sources[seq % len(sources)]
                work_date = D(m, day)
                adjusted = seq % 9 == 0
                att_rows.append(dict(
                    id=ids.take("attendance"), tenant_id=tenant, store_id=st, department_id=dept,
                    employee_id=emp, work_date=work_date, attendance_status=status,
                    late_minutes=15 if status == "LATE" else 0,
                    early_leave_minutes=20 if status == "EARLY_LEAVE" else 0,
                    leave_type="SICK" if status == "LEAVE" else None,
                    leave_hours=8.0 if status == "LEAVE" else 0.0,
                    overtime_hours=2.0 if status == "NORMAL" and seq % 4 == 0 else 0.0,
                    work_day_value=0.0 if status in ("ABSENT", "REST") else (0.5 if status == "LEAVE" else 1.0),
                    source_type=source, raw_snapshot_json={"status": status},
                    adjust_status="MANUALLY_ADJUSTED" if adjusted else "ORIGINAL",
                    adjust_reason="补卡确认" if adjusted else None,
                    adjusted_by=users["hradmin"] if adjusted else None,
                    adjusted_at=T(m, day, 18, 0) if adjusted else None,
                    created_at=T(m, day, 17, 0), updated_at=T(m, day, 18, 0) if adjusted else T(m, day, 17, 0)))
    o.ins("hr_attendance_daily", ["id", "tenant_id", "store_id", "department_id", "employee_id",
                                  "work_date", "attendance_status", "late_minutes",
                                  "early_leave_minutes", "leave_type", "leave_hours",
                                  "overtime_hours", "work_day_value", "source_type",
                                  "raw_snapshot_json", "adjust_status", "adjust_reason",
                                  "adjusted_by", "adjusted_at", "created_at", "updated_at"],
          att_rows)

    lock_rows = []
    for lid, t, st, pm, status, locked_by, locked_at in locks:
        lock_rows.append(dict(id=lid, tenant_id=t, store_id=st, period_month=pm,
                              lock_status=status, locked_by=locked_by, locked_at=locked_at,
                              created_at=T(1, 6), updated_at=locked_at or T(1, 6)))
    o.ins("hr_attendance_period_lock", ["id", "tenant_id", "store_id", "period_month",
                                        "lock_status", "locked_by", "locked_at", "created_at",
                                        "updated_at"], lock_rows)

    plan_rows = []
    for (pid, t, st, dept, title, code, name, ptype, self_eval, grades, status, created_by) in perf_plans:
        plan_rows.append(dict(id=pid, tenant_id=t, store_id=st, department_id=dept, job_title=title,
                              plan_code=code, plan_name=name, period_type=ptype,
                              enable_self_eval=self_eval, grade_rules_json=grades,
                              status=status, created_by=created_by, created_at=T(1, 6),
                              updated_at=T(1, 6)))
    o.ins("hr_perf_plan", ["id", "tenant_id", "store_id", "department_id", "job_title", "plan_code",
                           "plan_name", "period_type", "enable_self_eval", "grade_rules_json",
                           "status", "created_by", "created_at", "updated_at"], plan_rows)
    o.ins("hr_perf_plan_item", ["id", "tenant_id", "store_id", "plan_id", "item_code",
                                "item_name", "source_type", "scoring_mode", "direction", "weight",
                                "default_target", "cap_score", "deduction_rule_json", "sort_order",
                                "created_at", "updated_at"], plan_items)

    review_rows, review_item_rows = [], []
    for i, (period_key, status) in enumerate(review_specs):
        rid = ids.take("perf_review")
        emp = review_emps[i % len(review_emps)]
        st, dept = emp_meta[emp]
        m = int(period_key.split("-")[1])
        plan_id = perf_plans[0][0]
        created = T(m, 1, 9, 0)
        confirmed_at = T(m, 3, 10, 0) if status == "CONFIRMED" else None
        apr_id = None
        if status == "PENDING_APPROVAL":
            apr_id = ids.take("apr_instance")
            approval_candidates.append(dict(instance_id=apr_id, biz_type="HR_PERFORMANCE",
                                            biz_id=rid, biz_no=f"PR-2026-{tenant}-{emp}-{m:02d}",
                                            store_id=st, applicant_id=users["hradmin"],
                                            title=f"绩效定档审批 {period_key}",
                                            rule_id=8020 if tenant == 1001 else 8211,
                                            total_steps=1, status="PENDING", current_step=1,
                                            created_at=created, summary_json=None))
        review_rows.append(dict(
            id=rid, tenant_id=tenant, store_id=st, department_id=dept, plan_id=plan_id,
            period_type="MONTHLY", period_key=period_key, employee_id=emp,
            review_no=f"PR-2026-{tenant}-{emp}-{m:02d}", status=status,
            approval_instance_id=apr_id,
            self_eval_score=90.0 if status in ("CONFIRMED", "PENDING_APPROVAL", "MANAGER_EVAL") else None,
            self_eval_comment="本月完成重点客户跟进" if status != "DRAFT" else None,
            system_total_score=86.0 + (i % 5), system_grade="A" if status != "DRAFT" else None,
            final_grade="A" if status == "CONFIRMED" else None,
            snapshot_frozen=status == "CONFIRMED", confirmed_at=confirmed_at,
            confirmed_by=users["gm"] if status == "CONFIRMED" else None,
            created_at=created, updated_at=confirmed_at or created))
        for k, (code, name, src, mode, direction, weight, target, cap) in enumerate([
            ("SALES_DELIVERED_COUNT", "交车台数", "BIZ_AUTO", "WEIGHTED", "POSITIVE", 60.00, 10.0, 120.00),
            ("ATTENDANCE_RATE", "考勤出勤率", "ATTENDANCE_AUTO", "WEIGHTED", "POSITIVE", 40.00, 100.0, 100.00),
        ]):
            review_item_rows.append(dict(
                id=ids.take("perf_review_item"), tenant_id=tenant, store_id=st, review_id=rid,
                plan_item_id=plan_items[0]["id"] + k if tenant == 1001 else plan_items[0]["id"] + k,
                item_code=code, item_name=name, source_type=src, scoring_mode=mode,
                direction=direction, weight=weight, target_value=target,
                actual_value=8.0 if k == 0 else 100.0, score=80.0 if k == 0 else 100.0,
                cap_score=cap, weighted_score=48.0 if k == 0 else 40.0, deduction_score=0.0,
                snapshot_flag=status == "CONFIRMED",
                snapshot_value_json={"actual": 8 if k == 0 else 100},
                created_at=created, updated_at=created))
    o.ins("hr_perf_review", ["id", "tenant_id", "store_id", "department_id", "plan_id",
                             "period_type", "period_key", "employee_id", "review_no", "status",
                             "approval_instance_id", "self_eval_score", "self_eval_comment",
                             "system_total_score", "system_grade", "final_grade",
                             "snapshot_frozen", "confirmed_at", "confirmed_by", "created_at",
                             "updated_at"], review_rows)
    o.ins("hr_perf_review_item", ["id", "tenant_id", "store_id", "review_id", "plan_item_id",
                                  "item_code", "item_name", "source_type", "scoring_mode",
                                  "direction", "weight", "target_value", "actual_value", "score",
                                  "cap_score", "weighted_score", "deduction_score",
                                  "snapshot_flag", "snapshot_value_json", "created_at",
                                  "updated_at"], review_item_rows)

    sync_logs = []
    log_statuses = ["SUCCESS", "PARTIAL_SUCCESS", "FAILED", "RUNNING"]
    if tenant == 1001:
        for i in range(12):
            m = i + 1
            st = "SUCCESS" if m == 12 else log_statuses[i % len(log_statuses)]
            started = T(m, 5, 2, 0)
            finished = started + dt.timedelta(minutes=2) if st != "RUNNING" else None
            sync_logs.append(dict(id=ids.take("sync_log"), tenant_id=tenant, store_id=1101,
                                  provider_type=["MOCK", "DINGTALK", "WECOM"][i % 3],
                                  sync_type="ATTENDANCE" if i % 2 == 0 else "ORG",
                                  start_date=D(m, 1), end_date=D(m, 10), status=st,
                                  total_count=60, success_count=58 if st == "PARTIAL_SUCCESS" else 60,
                                  failed_count=2 if st == "PARTIAL_SUCCESS" else 0,
                                  skipped_adjusted_count=1 if st == "PARTIAL_SUCCESS" else 0,
                                  error_summary="2 条记录字段缺失" if st == "PARTIAL_SUCCESS" else None,
                                  triggered_by="DEMO_SEED", triggered_by_user_id=users["hradmin"],
                                  started_at=started, finished_at=finished, created_at=started,
                                  updated_at=finished or started))
    else:
        o.ins("hr_ext_sync_config", ["id", "tenant_id", "provider_type", "corp_id", "app_key",
                                     "app_secret_encrypted", "sync_enabled", "auto_sync_cron",
                                     "last_sync_at", "created_at", "updated_at"],
              [(21501, tenant, "MOCK", "CORP-B1-DEMO", "ding-b-demo-key", None, False, "0 2 * * *",
                T(12, 20, 2, 0), T(1, 6), T(12, 20, 2, 0))])
        for i in range(4):
            m = [2, 5, 8, 11][i]
            st = log_statuses[i % len(log_statuses)]
            started = T(m, 5, 2, 0)
            finished = started + dt.timedelta(minutes=2) if st != "RUNNING" else None
            sync_logs.append(dict(id=ids.take("sync_log"), tenant_id=tenant, store_id=1201,
                                  provider_type=["MOCK", "DINGTALK", "WECOM", "MANUAL"][i],
                                  sync_type="ATTENDANCE" if i % 2 == 0 else "ORG",
                                  start_date=D(m, 1), end_date=D(m, 10), status=st,
                                  total_count=40, success_count=40 if st == "SUCCESS" else 37,
                                  failed_count=0 if st == "SUCCESS" else 3,
                                  skipped_adjusted_count=0, error_summary=None,
                                  triggered_by="DEMO_SEED", triggered_by_user_id=3111,
                                  started_at=started, finished_at=finished, created_at=started,
                                  updated_at=finished or started))
    o.ins("hr_ext_sync_log", ["id", "tenant_id", "store_id", "provider_type", "sync_type",
                              "start_date", "end_date", "status", "total_count", "success_count",
                              "failed_count", "skipped_adjusted_count", "error_summary",
                              "triggered_by", "triggered_by_user_id", "started_at",
                              "finished_at", "created_at", "updated_at"], sync_logs)


def gen_misc(o, cfg, ids, sales_ctx, aft_ctx, parts_ctx):
    tenant = cfg["tenant"]
    stores = cfg["stores"]
    users = cfg["users"]
    admin = users["admin"]
    gfinance = users.get("gfinance", admin)
    if tenant == 1001:
        outbox_n, audit_n, plt_n, file_n, session_n, msg_n = 45, 150, 18, 18, 10, 80
        grants = [
            (31201, tenant, 1001, 3001, 8201, "READ_ONLY", "排查交期问题", "ACTIVE", T(12, 31, 23, 59)),
            (31202, tenant, 1001, 3001, 8201, "READ_ONLY", "月度对账核查", "ACTIVE", T(12, 31, 23, 59)),
            (31203, tenant, 1001, 3001, 8201, "LIMITED_WRITE", "临时修复配置", "ACTIVE", T(12, 31, 23, 59)),
            (31204, tenant, 1001, 3001, 8201, "READ_ONLY", "历史问题排查", "REVOKED", T(9, 30, 23, 59)),
            (31205, tenant, 1001, 3001, 8201, "READ_ONLY", "历史问题排查", "REVOKED", T(8, 31, 23, 59)),
            (31206, tenant, 1001, 3001, 8201, "READ_ONLY", "历史问题排查", "REVOKED", T(7, 31, 23, 59)),
            (31207, tenant, 1001, 3001, 8201, "LIMITED_WRITE", "历史问题排查", "REVOKED", T(6, 30, 23, 59)),
            (31208, tenant, 1001, 3001, 8201, "READ_ONLY", "过期授权", "EXPIRED", T(5, 31, 23, 59)),
            (31209, tenant, 1001, 3001, 8201, "READ_ONLY", "过期授权", "EXPIRED", T(4, 30, 23, 59)),
        ]
    else:
        outbox_n, audit_n, plt_n, file_n, session_n, msg_n = 25, 90, 10, 12, 5, 45
        grants = [
            (32201, tenant, 1002, 3101, 8201, "READ_ONLY", "排查租户 B 问题", "ACTIVE", T(12, 31, 23, 59)),
            (32202, tenant, 1002, 3101, 8201, "READ_ONLY", "历史授权", "REVOKED", T(8, 31, 23, 59)),
        ]

    # outbox
    outbox_rows = []
    for i in range(outbox_n):
        month = (i % 12) + 1
        day = 5 + (i % 20)
        when = T(month, day, 9, 0)
        if i < outbox_n - 5:
            status = "SENT"
            retry = 0
            err = None
            next_retry = None
        elif i < outbox_n - 2:
            status = "DEAD_LETTER"
            retry = 5
            err = "下游处理超时"
            next_retry = when + dt.timedelta(hours=1)
        elif i < outbox_n - 1:
            status = "PENDING"
            retry = 0
            err = None
            next_retry = T(12, 31, 23, 59, 2099 - 1900) if False else dt.datetime(2099, 12, 31, 23, 59)
        else:
            status = "PROCESSING"
            retry = 0
            err = None
            next_retry = None
        outbox_rows.append(dict(
            id=ids.take("outbox"), tenant_id=tenant, store_id=stores[i % len(stores)],
            event_type="VehicleDeliveredEvent" if i % 2 == 0 else "WorkOrderClosedEvent",
            biz_key=f"OUTBOX-2026-{tenant}-{i + 1:03d}", payload_json={"note": "demo"},
            status=status, retry_count=retry, max_retries=5, next_retry_at=next_retry,
            last_error=err, created_at=when, updated_at=when))
    o.ins("sys_outbox_event", ["id", "tenant_id", "store_id", "event_type", "biz_key",
                               "payload_json", "status", "retry_count", "max_retries",
                               "next_retry_at", "last_error", "created_at", "updated_at"], outbox_rows)

    # audit logs
    audit_rows = []
    categories = ["WRITE", "SENSITIVE_READ", "AUTH", "APPROVAL"]
    risks = ["HIGH", "NORMAL", "SENSITIVE_READ"]
    actors = ["HUMAN", "AGENT", "IMPERSONATED"]
    actions = ["SALES_ORDER_UPDATED", "CUSTOMER_PII_REVEALED", "AUTH_LOGIN_SUCCESS",
               "APPROVAL_APPROVED", "CSV_EXPORT", "WORK_ORDER_UPDATED", "VEHICLE_LOCKED",
               "AUTH_LOGIN_FAILED", "REFUND_APPROVED", "INVOICE_ISSUED"]
    op_ids = [u for u in users.values() if u]
    for i in range(audit_n):
        month = (i % 12) + 1
        day = 2 + (i % 25)
        when = T(month, min(day, 28), 10, i % 60)
        cat = categories[i % len(categories)]
        actor = actors[i % len(actors)]
        result = "FAIL" if i % 9 == 0 else "SUCCESS"
        if actor == "AGENT":
            operator_id = users.get("sa1", admin)
            action = "AGENT_TOOL_SEARCH_ERP_HELP_DOCS"
            delegated_by = operator_id
        elif actor == "IMPERSONATED":
            operator_id = admin
            action = "SUPPORT_READ_ACCESS"
            delegated_by = 8201
        else:
            operator_id = op_ids[i % len(op_ids)]
            action = actions[i % len(actions)]
            delegated_by = None
        audit_rows.append(dict(
            id=ids.take("sys_audit"), tenant_id=tenant, store_id=stores[i % len(stores)],
            category=cat, risk_level=risks[i % len(risks)],
            operator_id=operator_id, operator_name=f"演示用户{i % 5 + 1}",
            action=action, target_type="DEMO", target_id=1000 + i,
            biz_no=f"BIZ-{tenant}-{i + 1:03d}", vin=f"VIN-A-EXP-{5201 + (i % 30)}" if tenant == 1001 else None,
            summary="演示审计记录", result=result, actor_type=actor,
            delegated_by_user_id=delegated_by,
            client_ip="127.0.0.1", trace_id=f"{tenant:04x}{i:028x}",
            changed_fields_json={"field": "demo"} if cat == "WRITE" else None,
            created_at=when, updated_at=when))
    o.ins("sys_audit_log", ["id", "tenant_id", "store_id", "category", "risk_level",
                            "operator_id", "operator_name", "action", "target_type", "target_id",
                            "biz_no", "vin", "summary", "result", "actor_type",
                            "delegated_by_user_id", "client_ip", "trace_id",
                            "changed_fields_json", "created_at", "updated_at"], audit_rows)

    # platform audit logs
    plt_rows = []
    plt_actions = ["PLATFORM_LOGIN_SUCCESS", "PLATFORM_LOGIN_FAILED", "SUPPORT_GRANT_ISSUED",
                   "SUPPORT_IMPERSONATE", "SUPPORT_GRANT_REVOKED", "TENANT_PLAN_CHANGED",
                   "TENANT_UPDATED", "PLAN_UPDATED"]
    for i in range(plt_n):
        month = (i % 12) + 1
        day = 3 + (i % 24)
        when = T(month, min(day, 28), 10, i % 60)
        action = plt_actions[i % len(plt_actions)]
        plt_rows.append(dict(
            id=ids.take("plt_audit"), platform_user_id=8201, platform_user_name="平台运营",
            action=action, target_tenant_id=tenant, target_type="TENANT",
            target_id=tenant, summary="演示平台审计", result="FAIL" if "FAILED" in action else "SUCCESS",
            created_at=when, updated_at=when))
    o.ins("plt_audit_log", ["id", "platform_user_id", "platform_user_name", "action",
                            "target_tenant_id", "target_type", "target_id", "summary", "result",
                            "created_at", "updated_at"], plt_rows)

    # support grants + sessions
    grant_rows = []
    for gid, t, target, granted_by, plat_user, scope, reason, status, expires in grants:
        revoked_at = expires - dt.timedelta(days=1) if status == "REVOKED" else None
        created_at = expires - dt.timedelta(days=30)
        grant_rows.append(dict(
            id=gid, target_tenant_id=target, granted_by_user_id=granted_by,
            platform_user_id=plat_user, grant_scope=scope, reason=reason, status=status,
            expires_at=expires, revoked_at=revoked_at, created_at=created_at,
            updated_at=revoked_at or created_at))
    o.ins("plt_support_grant", ["id", "target_tenant_id", "granted_by_user_id", "platform_user_id",
                                "grant_scope", "reason", "status", "expires_at", "revoked_at",
                                "created_at", "updated_at"], grant_rows)
    sess_rows = []
    active_grants = [g[0] for g in grants if g[7] == "ACTIVE"]
    for i in range(session_n if tenant == 1002 else 4):
        gid = active_grants[i % len(active_grants)]
        sess_rows.append(dict(
            token=f"demo-support-session-{tenant}-{i + 1:03d}", platform_user_id=8201,
            grant_id=gid, target_tenant_id=tenant,
            expires_at=T(12, 31, 23, 59), created_at=T(12, 20 + i, 10, 0),
            updated_at=T(12, 20 + i, 10, 0)))
    o.ins("plt_support_session", ["token", "platform_user_id", "grant_id", "target_tenant_id",
                                  "expires_at", "created_at", "updated_at"], sess_rows)

    # file objects
    file_rows = []
    biz_types = ["RECEPTION_PHOTO", "DRIVING_LICENSE", "CONTRACT_PDF", "ID_CARD"]
    for i in range(file_n):
        bt = biz_types[i % len(biz_types)]
        ext = {"RECEPTION_PHOTO": "jpg", "DRIVING_LICENSE": "jpg", "CONTRACT_PDF": "pdf", "ID_CARD": "jpg"}[bt]
        file_rows.append(dict(
            id=ids.take("file"), tenant_id=tenant, store_id=stores[i % len(stores)], biz_type=bt,
            biz_id=7000 + i, object_key=f"demo/{tenant}/{bt.lower()}/{i + 1}.{ext}",
            file_name=f"demo-{i + 1}.{ext}",
            mime_type="application/pdf" if ext == "pdf" else "image/jpeg",
            size_bytes=102400 + i * 1024, is_bound=(i % 5 != 0),
            created_at=T((i % 12) + 1, 10, 9, 0), updated_at=T((i % 12) + 1, 10, 9, 0)))
    o.ins("mst_file_object", ["id", "tenant_id", "store_id", "biz_type", "biz_id", "object_key",
                              "file_name", "mime_type", "size_bytes", "is_bound", "created_at",
                              "updated_at"], file_rows)

    # oauth client (tenant B) + grants
    if tenant == 1002:
        o.ins("agt_oauth_client", ["id", "tenant_id", "client_id", "client_name", "client_type",
                                   "redirect_uris_json", "allowed_scopes", "status", "created_at",
                                   "updated_at"],
              [(40201, tenant, "demo-mcp-client-b", "Demo MCP Client B", "PRE_REGISTERED",
                '["http://127.0.0.1:*/callback","http://localhost:*/callback"]', "erp:l1:read",
                "ACTIVE", T(1, 6), T(1, 6))])
    grant_users = [3002, 3018, 3016, 3021, 3003, 3034] if tenant == 1001 else [3004, 3108, 3109, 3101]
    grant_count = 6 if tenant == 1001 else 4
    client = "demo-mcp-client" if tenant == 1001 else "demo-mcp-client-b"
    og_rows = []
    for i in range(grant_count):
        st = "ACTIVE" if i < grant_count - 2 else "REVOKED"
        when = T((i % 12) + 1, 10, 9, 0)
        og_rows.append(dict(
            id=ids.take("oauth_grant"), tenant_id=tenant, user_id=grant_users[i % len(grant_users)],
            client_id=client, scopes="erp:l1:read", allowed_store_ids_json=[stores[i % len(stores)]],
            refresh_token_hash=f"demo-refresh-hash-{tenant}-{i + 1}", status=st,
            last_used_at=when + dt.timedelta(days=2),
            revoked_at=when + dt.timedelta(days=5) if st == "REVOKED" else None,
            expires_at=T(12, 31, 23, 59), created_at=when, updated_at=when + dt.timedelta(days=2)))
    o.ins("agt_oauth_grant", ["id", "tenant_id", "user_id", "client_id", "scopes",
                              "allowed_store_ids_json", "refresh_token_hash", "status",
                              "last_used_at", "revoked_at", "expires_at", "created_at",
                              "updated_at"], og_rows)

    # assistant sessions + messages
    asst_users = [3002, 3011, 3003, 3018, 3005] if tenant == 1001 else [3004, 3105, 3102, 3110, 3103]
    sess_ids = []
    sess_rows = []
    for i in range(session_n):
        sid = ids.take("ai_session")
        sess_ids.append(sid)
        uid = asst_users[i % len(asst_users)]
        when = T((i % 12) + 1, 12, 14, 0)
        sess_rows.append(dict(
            id=sid, tenant_id=tenant, user_id=uid, title=f"演示会话 {i + 1}",
            last_page_path="/sales-orders", message_count=3, deleted=(i % 5 == 4),
            created_at=when, updated_at=when))
    o.ins("ai_assistant_session", ["id", "tenant_id", "user_id", "title", "last_page_path",
                                   "message_count", "deleted", "created_at", "updated_at"], sess_rows)
    msg_rows = []
    for i in range(msg_n):
        sid = sess_ids[i % len(sess_ids)]
        uid = asst_users[i % len(asst_users)]
        when = T((i % 12) + 1, 12, 14, 10 + (i % 40))
        role = "USER" if i % 2 == 0 else "ASSISTANT"
        fb = ["UP", "DOWN", None][i % 3] if role == "ASSISTANT" else None
        msg_rows.append(dict(
            id=ids.take("ai_message"), tenant_id=tenant, session_id=sid, user_id=uid,
            role=role, content="交车需要满足哪些条件？" if role == "USER" else "交车需满足收款结清、PDI 合格等条件。",
            page_path="/delivery", references_json=[{"section": "vehicle-sales-and-delivery"}],
            routes_json=["/delivery"], model="demo-llm", prompt_tokens=120,
            completion_tokens=80, latency_ms=320,
            fallback_mode=["LLM", "OFFLINE_SEARCH", "LLM_ERROR"][i % 3],
            feedback=fb, feedback_reason="有帮助" if fb == "UP" else ("回答不准确" if fb == "DOWN" else None),
            created_at=when, updated_at=when))
    o.ins("ai_assistant_message", ["id", "tenant_id", "session_id", "user_id", "role", "content",
                                   "page_path", "references_json", "routes_json", "model",
                                   "prompt_tokens", "completion_tokens", "latency_ms",
                                   "fallback_mode", "feedback", "feedback_reason", "created_at",
                                   "updated_at"], msg_rows)


def gen_analytics(out, cfg, base_id):
    tenant = cfg["tenant"]
    stores = cfg["stores"]
    idc = IdGen(dict(a=base_id))
    if tenant == 1001:
        brand_spu = [(3501, 3601), (3504, 3604), (3506, 3606)]
        channel_id, campaign_id = 8103, 8201
    else:
        brand_spu = [(3511, 3611), (3513, 3614)]
        channel_id, campaign_id = 8153, 8253
    sales_rows, inv_rows, fin_rows, aft_rows, crm_rows = [], [], [], [], []
    for si, store in enumerate(stores):
        for m in range(1, 13):
            b1, s1 = brand_spu[si % len(brand_spu)]
            b2, s2 = brand_spu[(si + 1) % len(brand_spu)]
            # daily sales summary: two snapshot days per month
            for day, (b, s) in [(7, (b2, s2)), (9, (b1, s1)), (17, (b1, s1)), (21, (b2, s2)), (26, (b1, s1))]:
                cnt = 1 + (si + m + day) % 4
                rev = cnt * 16000000
                sales_rows.append(dict(
                    id=idc.take("a"), tenant_id=tenant, store_id=store,
                    stat_date=D(m, day), brand_id=b, spu_id=s, new_order_count=cnt,
                    new_order_amount_cents=rev, signed_contract_count=cnt,
                    delivery_count=cnt, delivery_revenue_cents=rev,
                    vehicle_revenue_cents=rev - 300000 * cnt,
                    derivative_revenue_cents=300000 * cnt, finance_count=cnt // 2,
                    delivery_cycle_days_sum=7 * cnt, delivery_cycle_count=cnt,
                    refund_order_count=1 if (m == 11 and day == 20) else 0,
                    created_at=T(m, day, 23, 0), updated_at=T(m, day, 23, 0)))
            # inventory snapshot mid-month and month-end
            for snap_day in (14, 28):
                inv_rows.append(dict(
                    id=idc.take("a"), tenant_id=tenant, store_id=store, snapshot_date=D(m, snap_day),
                    brand_id=b1, spu_id=s1, in_transit_count=2, in_stock_count=5,
                    sales_locked_count=1, transfer_locked_count=1, pdi_passed_count=2,
                    damaged_locked_count=0, age_0_30_count=3, age_31_60_count=2,
                    age_61_90_count=1, age_90_plus_count=1, cert_pledged_count=1,
                    stock_purchase_cost_cents=82000000, created_at=T(m, snap_day, 23, 0),
                    updated_at=T(m, snap_day, 23, 0)))
            # monthly finance summary
            fin_rows.append(dict(
                id=idc.take("a"), tenant_id=tenant, store_id=store,
                accounting_period=f"2026-{m:02d}", brand_id=0, is_internal_transfer=False,
                delivery_count=4, delivery_revenue_cents=64000000,
                snapshot_cost_cents=58000000, snapshot_gross_margin_cents=6000000,
                dynamic_cost_cents=57500000, dynamic_gross_margin_cents=6500000,
                rebate_deduction_cents=500000, negative_margin_count=0,
                internal_transfer_count=1, internal_transfer_amount_cents=12000000,
                received_cents=64000000, paid_cents=52000000, refund_cents=0,
                penalty_retained_cents=0, invoice_count=4, invoice_amount_cents=64000000,
                created_at=T(m, 28, 23, 0), updated_at=T(m, 28, 23, 0)))
            # daily aftersales summary (two sample days per month)
            for ad in (11, 20):
                aft_rows.append(dict(
                    id=idc.take("a"), tenant_id=tenant, store_id=store, stat_date=D(m, ad),
                    repair_type=["MAINTENANCE", "REPAIR", "ACCIDENT", "WARRANTY", "PDI_INSTALL", "REWORK"][(m + si + ad) % 6],
                    visit_count=3, net_revenue_cents=60000, labor_revenue_cents=36000,
                    part_revenue_cents=24000, fifo_cost_cents=12000, direct_margin_cents=48000,
                    rework_count=0, reversal_count=0, reversal_refund_cents=0,
                    reversal_supplement_cents=0, part_outbound_cost_cents=12000,
                    created_at=T(m, ad, 23, 0), updated_at=T(m, ad, 23, 0)))
            # daily crm funnel summary (two sample days per month)
            for cd in (14, 20):
                crm_rows.append(dict(
                    id=idc.take("a"), tenant_id=tenant, store_id=store, stat_date=D(m, cd),
                    channel_id=channel_id, campaign_id=campaign_id, new_lead_count=4,
                    following_lead_count=2, visited_lead_count=1, ordered_lead_count=1,
                    lost_lead_count=1, ad_spend_cents=300000, deal_revenue_cents=16000000,
                    deal_gross_margin_cents=2500000, care_due_count=2,
                    care_completed_count=1, care_overdue_count=1, care_appointed_count=1,
                    care_appointed_arrived_count=1, created_at=T(m, cd, 23, 0),
                    updated_at=T(m, cd, 23, 0)))
    out.ins("ana_daily_sales_summary", ["id", "tenant_id", "store_id", "stat_date", "brand_id",
                                        "spu_id", "new_order_count", "new_order_amount_cents",
                                        "signed_contract_count", "delivery_count",
                                        "delivery_revenue_cents", "vehicle_revenue_cents",
                                        "derivative_revenue_cents", "finance_count",
                                        "delivery_cycle_days_sum", "delivery_cycle_count",
                                        "refund_order_count", "created_at", "updated_at"], sales_rows)
    out.ins("ana_daily_inventory_snapshot", ["id", "tenant_id", "store_id", "snapshot_date",
                                             "brand_id", "spu_id", "in_transit_count",
                                             "in_stock_count", "sales_locked_count",
                                             "transfer_locked_count", "pdi_passed_count",
                                             "damaged_locked_count", "age_0_30_count",
                                             "age_31_60_count", "age_61_90_count",
                                             "age_90_plus_count", "cert_pledged_count",
                                             "stock_purchase_cost_cents", "created_at",
                                             "updated_at"], inv_rows)
    out.ins("ana_monthly_finance_summary", ["id", "tenant_id", "store_id", "accounting_period",
                                            "brand_id", "is_internal_transfer", "delivery_count",
                                            "delivery_revenue_cents", "snapshot_cost_cents",
                                            "snapshot_gross_margin_cents", "dynamic_cost_cents",
                                            "dynamic_gross_margin_cents", "rebate_deduction_cents",
                                            "negative_margin_count", "internal_transfer_count",
                                            "internal_transfer_amount_cents", "received_cents",
                                            "paid_cents", "refund_cents", "penalty_retained_cents",
                                            "invoice_count", "invoice_amount_cents", "created_at",
                                            "updated_at"], fin_rows)
    out.ins("ana_daily_aftersales_summary", ["id", "tenant_id", "store_id", "stat_date",
                                             "repair_type", "visit_count", "net_revenue_cents",
                                             "labor_revenue_cents", "part_revenue_cents",
                                             "fifo_cost_cents", "direct_margin_cents",
                                             "rework_count", "reversal_count",
                                             "reversal_refund_cents", "reversal_supplement_cents",
                                             "part_outbound_cost_cents", "created_at",
                                             "updated_at"], aft_rows)
    out.ins("ana_daily_crm_funnel_summary", ["id", "tenant_id", "store_id", "stat_date",
                                             "channel_id", "campaign_id", "new_lead_count",
                                             "following_lead_count", "visited_lead_count",
                                             "ordered_lead_count", "lost_lead_count",
                                             "ad_spend_cents", "deal_revenue_cents",
                                             "deal_gross_margin_cents", "care_due_count",
                                             "care_completed_count", "care_overdue_count",
                                             "care_appointed_count",
                                             "care_appointed_arrived_count", "created_at",
                                             "updated_at"], crm_rows)


def build_part_po_plan(tenant):
    if tenant == 1001:
        spec = [("DRAFT", 5), ("PENDING_APPROVAL", 6), ("APPROVED", 6),
                ("PARTIAL_RECEIVED", 6), ("COMPLETED", 9), ("CANCELLED", 4)]
    else:
        spec = [("DRAFT", 2), ("PENDING_APPROVAL", 2), ("APPROVED", 2),
                ("PARTIAL_RECEIVED", 2), ("COMPLETED", 4), ("CANCELLED", 2)]
    out = []
    k = 0
    for st, n in spec:
        for _ in range(n):
            k += 1
            if st in ("COMPLETED", "PARTIAL_RECEIVED", "APPROVED"):
                out.append((st, 2))
            else:
                out.append((st, 2 if k % 2 == 0 else 1))
    return out


PLAN_A = dict(
    unit_count=36, order_unit_count=19, in_transit_count=4,
    po_statuses=[("DRAFT", 2)] * 4 + [("PENDING_APPROVAL", 2)] * 4 + [("APPROVED", 2)] * 6 +
                [("PARTIAL_RECEIVED", 2)] * 3 + [("COMPLETED", 2)] * 5 + [("CANCELLED", 2)] * 2,
    order_statuses=(["DRAFT"] * 3 + ["PENDING_APPROVAL"] * 2 + ["SIGNED"] * 3 +
                    ["DEPOSIT_PAID"] * 3 + ["FULL_PAID"] * 2 + ["DELIVERY_APPROVED"] * 2 +
                    ["DELIVERED"] * 9 + ["REFUNDING"] * 2 + ["CANCELLED"] * 4),
    pre_order_statuses=["PENDING_APPROVAL", "PENDING_APPROVAL", "SIGNED", "DEPOSIT_PAID",
                        "CANCELLED", "CANCELLED"],
    transfer_statuses=["DRAFT"] * 3 + ["PENDING_APPROVAL"] * 3 + ["APPROVED"] * 2 +
                      ["SHIPPED"] * 3 + ["RECEIVED"] * 5 + ["CANCELLED"] * 2,
    stocktake_statuses=["IN_PROGRESS"] + ["COMPLETED"] * 7 + ["CANCELLED"] * 2,
    reception_statuses=["CONVERTED"] * 14 + ["DRAFT"] * 2 + ["CANCELLED"] * 2,
    wo_statuses=["RECEPTION"] * 3 + ["ESTIMATED"] * 3 + ["DISPATCHED"] * 3 + ["IN_REPAIR"] * 3 +
                 ["QC_PASSED"] * 3 + ["SETTLED"] * 3 + ["CLOSED"] * 4 + ["CANCELLED"] * 2,
    reversal_statuses=["PENDING"] * 2 + ["APPROVED"] * 2 + ["REJECTED"] * 2 +
                      ["CANCELLED"] * 2 + ["COMPLETED"] * 4,
    part_po_plan=build_part_po_plan(1001),
    part_return_count=7,
    part_transfer_statuses=["DRAFT"] * 3 + ["APPROVED"] * 2 + ["SHIPPED"] * 4 +
                           ["RECEIVED"] * 7 + ["CANCELLED"] * 2,
    part_stocktake_statuses=["IN_PROGRESS"] + ["PENDING_APPROVAL"] * 2 + ["COMPLETED"] * 7 +
                             ["CANCELLED"] * 2,
)
PLAN_B = dict(
    unit_count=16, order_unit_count=8, in_transit_count=2,
    po_statuses=[("DRAFT", 2)] * 2 + [("PENDING_APPROVAL", 2)] * 2 + [("APPROVED", 2)] * 2 +
                [("PARTIAL_RECEIVED", 2)] * 1 + [("COMPLETED", 2)] * 2 + [("CANCELLED", 2)] * 1,
    order_statuses=["DRAFT", "PENDING_APPROVAL", "SIGNED", "DEPOSIT_PAID", "FULL_PAID",
                    "DELIVERY_APPROVED", "DELIVERED", "DELIVERED", "DELIVERED", "REFUNDING",
                    "CANCELLED", "CANCELLED"],
    pre_order_statuses=["PENDING_APPROVAL", "CANCELLED"],
    transfer_statuses=["DRAFT", "PENDING_APPROVAL", "APPROVED", "SHIPPED", "RECEIVED", "CANCELLED"],
    stocktake_statuses=["COMPLETED"] * 3 + ["CANCELLED"],
    reception_statuses=["CONVERTED"] * 5 + ["DRAFT"],
    wo_statuses=["RECEPTION", "ESTIMATED", "DISPATCHED", "IN_REPAIR", "QC_PASSED", "SETTLED",
                 "CLOSED", "CLOSED", "CLOSED", "CANCELLED"],
    reversal_statuses=["PENDING", "APPROVED", "REJECTED", "COMPLETED"],
    part_po_plan=build_part_po_plan(1002),
    part_return_count=2,
    part_transfer_statuses=["DRAFT", "APPROVED", "SHIPPED", "RECEIVED", "RECEIVED", "CANCELLED"],
    part_stocktake_statuses=["PENDING_APPROVAL", "COMPLETED", "COMPLETED", "CANCELLED"],
)


def build_tenant(tenant, out_path):
    if tenant == 1001:
        cfg, ids, plan, base = A, IdGen(A_IDS), PLAN_A, 50001
        sku_msrp, sku_list = A_SKU_MSRP, A_SKU_LIST
    else:
        cfg, ids, plan, base = B, IdGen(B_IDS), PLAN_B, 52001
        sku_msrp, sku_list = B_SKU_MSRP, B_SKU_LIST
    o = Out()
    o.comment(f"=== Tenant {tenant} full-year 2026 expansion (generated) ===")
    ledger = Ledger(tenant, ids.cur["batch"], ids.cur["stock_txn"])
    approval_candidates = []
    gen_org_master(o, cfg, None, ids)
    sales_ctx = gen_vehicle_sales(o, cfg, ids, ledger, plan, sku_msrp, sku_list)
    aft_ctx = gen_aftersales(o, cfg, ids, plan, approval_candidates)
    parts_ctx = gen_parts_ops(o, cfg, ids, ledger, plan, approval_candidates)
    gen_finance_extras(o, cfg, ids, sales_ctx, aft_ctx, parts_ctx, approval_candidates)
    gen_crm(o, cfg, ids, sales_ctx, aft_ctx)
    gen_hr(o, cfg, ids, approval_candidates)
    gen_approvals(o, cfg, ids, approval_candidates, sales_ctx)
    gen_misc(o, cfg, ids, sales_ctx, aft_ctx, parts_ctx)
    o.dump(out_path)


def main():
    os.makedirs(PARTS, exist_ok=True)
    build_tenant(1001, os.path.join(PARTS, "10-tenant-a.sql"))
    build_tenant(1002, os.path.join(PARTS, "20-tenant-b.sql"))
    ana = Out()
    ana.comment("=== 2026 full-year analytics snapshots for tenants 1001 / 1002 (generated) ===")
    gen_analytics(ana, A, 50001)
    gen_analytics(ana, B, 52001)
    ana.dump(os.path.join(PARTS, "30-analytics.sql"))
    print("generated parts")


if __name__ == "__main__":
    main()
