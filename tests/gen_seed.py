# -*- coding: utf-8 -*-
"""
初始化数据与测试素材生成脚本。

用法：python tests/gen_seed.py
输出：
  sql/02_init_data.sql                      初始化数据（演示账号口令均为 123456）
  tests/media/seed/*                        物种图像、音频等样本文件（部署时复制到上传目录 seed/ 下）
  tests/media/identify/*                    识图、知音功能的上传测试文件

素材说明：图片为程序绘制的示意图，音频为程序合成的示意波形，
仅用于课程设计演示与可重复测试，来源标注为“程序生成示意素材”。
"""
import io
import os
import struct
import wave

import bcrypt
import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SQL_PATH = os.path.join(ROOT, 'sql', '02_init_data.sql')
SEED_DIR = os.path.join(ROOT, 'tests', 'media', 'seed')
IDENT_DIR = os.path.join(ROOT, 'tests', 'media', 'identify')
os.makedirs(SEED_DIR, exist_ok=True)
os.makedirs(IDENT_DIR, exist_ok=True)

PASSWORD = '123456'
QUESTION = '最喜欢的季节是哪个？'
ANSWER = '秋天'
def bcrypt_hash(raw):
    # jBCrypt 0.4 只识别 $2a$ 前缀，$2b$ 与 $2a$ 算法兼容，统一写成 $2a$
    return bcrypt.hashpw(raw.encode(), bcrypt.gensalt(rounds=10)).decode().replace('$2b$', '$2a$', 1)


PWD_HASH = bcrypt_hash(PASSWORD)
ANS_HASH = bcrypt_hash(ANSWER)

out = []


def q(v):
    """SQL 字面量"""
    if v is None:
        return 'NULL'
    if isinstance(v, (int, float)):
        return str(v)
    return "'" + str(v).replace('\\', '\\\\').replace("'", "''") + "'"


def ins(table, rows, cols=None):
    for row in rows:
        keys = cols or list(row.keys())
        out.append('INSERT INTO %s (%s) VALUES (%s);' % (
            table, ', '.join(keys), ', '.join(q(row[k]) for k in keys)))


def font(size):
    for name in ('msyh.ttc', 'simhei.ttf', 'simsun.ttc'):
        try:
            return ImageFont.truetype(os.path.join('C:/Windows/Fonts', name), size)
        except OSError:
            continue
    return ImageFont.load_default()


def draw_species(path, name, sci, category, index):
    """程序绘制的物种示意图：植物画树冠与树干，动物画身体与头部"""
    w, h = 480, 360
    img = Image.new('RGB', (w, h), (236, 245, 236) if category == 'PLANT' else (228, 240, 248))
    d = ImageDraw.Draw(img)
    rng = np.random.RandomState(index)
    base = (34, 120, 60) if category == 'PLANT' else (40, 90, 150)
    color = tuple(int(min(255, c + rng.randint(-30, 40))) for c in base)
    cx = int(w * (0.35 + rng.rand() * 0.3))
    if category == 'PLANT':
        ground = 300
        d.rectangle([0, ground, w, h], fill=(190, 175, 140))
        d.polygon([(cx - 14, ground), (cx + 14, ground), (cx + 8, 170), (cx - 8, 170)], fill=(110, 78, 48))
        for _ in range(5):
            r = int(rng.randint(45, 80))
            x = cx + int(rng.randint(-70, 70))
            y = 150 + int(rng.randint(-60, 50))
            d.ellipse([x - r, y - r, x + r, y + r], fill=color)
    else:
        d.ellipse([0, 250, w, 420], fill=(150, 185, 120))
        bw, bh = int(rng.randint(110, 170)), int(rng.randint(70, 110))
        by = 190
        d.ellipse([cx - bw, by - bh, cx + bw, by + bh], fill=color)
        hx, hy, hr = cx + bw - 10, by - bh + 10, int(rng.randint(32, 48))
        d.ellipse([hx - hr, hy - hr, hx + hr, hy + hr], fill=color)
        d.polygon([(hx + hr - 4, hy), (hx + hr + 36, hy + 8), (hx + hr - 4, hy + 14)], fill=(214, 140, 30))
        d.ellipse([hx + 12, hy - 14, hx + 22, hy - 4], fill=(255, 255, 255))
        d.ellipse([hx + 15, hy - 11, hx + 19, hy - 7], fill=(20, 20, 20))
        for lx in (cx - 50, cx + 30):
            d.rectangle([lx, by + bh - 10, lx + 12, by + bh + 70], fill=(70, 60, 50))
    d.rectangle([0, h - 96, w, h], fill=(255, 255, 255))
    d.text((16, h - 88), name, font=font(34), fill=(20, 60, 35))
    d.text((16, h - 46), sci, font=font(18), fill=(90, 100, 95))
    d.text((16, h - 22), '程序生成示意图 · 测试素材', font=font(14), fill=(150, 150, 150))
    img.save(path, 'PNG')


def draw_picture(path, title, index):
    """帖子、证明材料等通用示意图"""
    w, h = 480, 320
    rng = np.random.RandomState(1000 + index)
    img = Image.new('RGB', (w, h), tuple(int(c) for c in rng.randint(150, 230, 3)))
    d = ImageDraw.Draw(img)
    for _ in range(6):
        x, y, r = rng.randint(0, w), rng.randint(0, h - 70), rng.randint(20, 90)
        c = tuple(int(v) for v in rng.randint(40, 220, 3))
        d.ellipse([x - r, y - r, x + r, y + r], fill=c)
    d.rectangle([0, h - 70, w, h], fill=(255, 255, 255))
    d.text((14, h - 58), title, font=font(26), fill=(40, 60, 45))
    d.text((14, h - 24), '程序生成示意图 · 测试素材', font=font(14), fill=(150, 150, 150))
    img.save(path, 'PNG')


def synth(path, kind, index):
    """程序合成的示意音频：鸟鸣扫频、蛙鸣脉冲、虫鸣、风声环境音等"""
    rate = 22050
    dur = 2.4
    t = np.arange(int(rate * dur)) / rate
    rng = np.random.RandomState(index)
    if kind == 'bird':
        sig = np.zeros_like(t)
        for start in np.arange(0.2, dur - 0.5, 0.32):
            seg = (t >= start) & (t < start + 0.18)
            f = 1800 + 900 * (t[seg] - start) / 0.18 + (index % 5) * 120
            sig[seg] = np.sin(2 * np.pi * f * (t[seg] - start)) * np.hanning(seg.sum())
        sig += rng.randn(len(t)) * 0.02
    elif kind == 'frog':
        sig = np.zeros_like(t)
        for start in np.arange(0.1, dur - 0.3, 0.22):
            seg = (t >= start) & (t < start + 0.12)
            sig[seg] = np.sin(2 * np.pi * (420 + index * 8) * (t[seg] - start)) * np.hanning(seg.sum())
        sig += rng.randn(len(t)) * 0.03
    elif kind == 'insect':
        sig = np.sin(2 * np.pi * (4200 + index * 25) * t) * (np.sin(2 * np.pi * 9 * t) > 0.6) * 0.5
        sig += rng.randn(len(t)) * 0.02
    elif kind == 'mammal':
        sig = np.sin(2 * np.pi * (260 - 40 * t) * t) * np.hanning(len(t)) * 0.9
        sig += rng.randn(len(t)) * 0.04
    else:  # wind：环境声，用于待鉴定样本
        sig = rng.randn(len(t)) * 0.25
        kernel = np.ones(60) / 60
        sig = np.convolve(sig, kernel, mode='same')
    sig = sig / (np.abs(sig).max() + 1e-9) * 0.85
    data = (sig * 32767).astype('<i2')
    with wave.open(path, 'wb') as f:
        f.setnchannels(1)
        f.setsampwidth(2)
        f.setframerate(rate)
        f.writeframes(data.tobytes())


out.append('-- ------------------------------------------------------------')
out.append('-- 森知平台 初始化数据（由 tests/gen_seed.py 生成）')
out.append('-- 演示账号口令均为 123456；位置为构造的测试坐标；素材为程序生成示意图')
out.append('-- ------------------------------------------------------------')
out.append('USE senzhi;')
out.append('SET NAMES utf8mb4;')
out.append('')

# ---------------------------------------------------------------- 角色与账号
roles = [
    dict(id=1, code='SUPER_ADMIN', name='超级管理员', is_super=1, data_scope='ALL', remark='全系统数据范围，可管理超级管理员授权'),
    dict(id=2, code='ADMIN', name='系统管理员', is_super=0, data_scope='ALL', remark='账号、角色、内容审核、基础资料、接口配置和日志'),
    dict(id=3, code='ORG_MANAGER', name='单位管理者', is_super=0, data_scope='ORG', remark='管理本单位成员、项目、任务和成果统计'),
    dict(id=4, code='WORKER', name='作业人员', is_super=0, data_scope='SELF', remark='接收本单位分配的任务，采集并提交观察记录'),
    dict(id=5, code='EXPERT', name='专家', is_super=0, data_scope='SELF', remark='处理分配给本人的鉴定与问答，参与知识共建'),
    dict(id=6, code='USER', name='注册用户', is_super=0, data_scope='SELF', remark='个人识别、收藏、观察、社区分享和提问'),
]
ins('role', roles)

users = [
    # id, username, 姓名, 单位, 邮箱, 附加角色
    (1, 'admin', '森知超管', None, 'admin@senzhi.example', [1]),
    (2, 'manager', '林管员', None, 'manager@senzhi.example', [2]),
    (3, 'chenbai', '陈柏', 1, 'chenbai@bjlx.example', [3]),
    (4, 'liuqing', '柳青', 2, 'liuqing@sddi.example', [3]),
    (5, 'baiyang', '白杨', 1, 'baiyang@bjlx.example', [4]),
    (6, 'kesong', '柯松', 1, 'kesong@bjlx.example', [4]),
    (7, 'zhuqing', '竹青', 2, 'zhuqing@sddi.example', [4]),
    (8, 'sumulan', '苏木兰', None, 'sumulan@senzhi.example', [5]),
    (9, 'wendjuan', '闻鹃', None, 'wendjuan@senzhi.example', [5]),
    (10, 'luxun', '陆询', None, 'luxun@senzhi.example', [5]),
    (11, 'zhoul', '周莲', None, 'zhoulian@example.com', []),
    (12, 'wutai', '吴苔', None, 'wutai@example.com', []),
    (13, 'zhenglu', '郑芦', None, 'zhenglu@example.com', []),
]
ins('user', [dict(id=u[0], username=u[1], password_hash=PWD_HASH, real_name=u[2], email=u[4],
                  phone='1380000%04d' % u[0], status='ACTIVE', org_id=u[3],
                  security_question=QUESTION, security_answer_hash=ANS_HASH,
                  created_at='2026-11-20 09:00:00') for u in users])
ins('user_role', [dict(id=i * 10 + 6, user_id=u[0], role_id=6, granted_by=1, granted_at='2026-11-20 09:00:00')
                  for i, u in enumerate(users)]
    + [dict(id=u[0] * 10 + r, user_id=u[0], role_id=r, granted_by=1, granted_at='2026-11-20 09:05:00')
       for u in users for r in u[5]])

# ---------------------------------------------------------------- 单位、项目
ins('organization', [
    dict(id=1, name='京城林业调查队', intro='负责北京平原与山区森林生态系统调查', status='ACTIVE'),
    dict(id=2, name='山地生态研究中心', intro='开展山地生物多样性与鸟类同步调查', status='ACTIVE'),
])
ins('org_member', [
    dict(id=1, org_id=1, user_id=3, duty='单位管理者', status='ACTIVE'),
    dict(id=2, org_id=1, user_id=5, duty='地面走查作业人员', status='ACTIVE'),
    dict(id=3, org_id=1, user_id=6, duty='无人机操作员', status='ACTIVE'),
    dict(id=4, org_id=2, user_id=4, duty='单位管理者', status='ACTIVE'),
    dict(id=5, org_id=2, user_id=7, duty='地面走查作业人员', status='ACTIVE'),
])
ins('project', [
    dict(id=1, project_no='PRJ20261001001', org_id=1, name='秋季生物多样性调查', leader_id=3,
         description='奥林匹克森林公园及周边林地秋季本底调查', start_date='2026-09-01', end_date='2026-12-31', status='ACTIVE'),
    dict(id=2, project_no='PRJ20261002002', org_id=2, name='冬季鸟类同步调查', leader_id=4,
         description='西山山地越冬鸟类同步调查', start_date='2026-11-01', end_date='2027-01-31', status='ACTIVE'),
])
ins('project_member', [dict(id=1, project_id=1, user_id=5), dict(id=2, project_id=1, user_id=6),
                       dict(id=3, project_id=2, user_id=7)])

# ---------------------------------------------------------------- 作业区与分区
WA1 = '[[116.190000,39.950000],[116.200000,39.960000]]'
Z1 = '[[116.190000,39.950000],[116.195000,39.960000]]'
Z2 = '[[116.195000,39.950000],[116.200000,39.960000]]'
WA2 = '{"center":[116.390000,40.010000],"radius":800}'
WA3 = '[[116.050000,39.950000],[116.080000,39.950000],[116.090000,39.970000],[116.060000,39.980000]]'
ins('work_area', [
    dict(id=1, area_no='WA0001', org_id=1, name='林地A', habitat='城市林地', key_species='油松、国槐、灰喜鹊',
         region='北京市海淀区', center_lng=116.195, center_lat=39.955, boundary_type='RECT', boundary=WA1,
         boundary_version=1, status='ACTIVE', manager_id=3, description='构造的测试作业区，用于演示分区与区内任务'),
    dict(id=2, area_no='WA0002', org_id=1, name='湿地B', habitat='城市湿地', key_species='绿头鸭、白鹭、芦苇',
         region='北京市朝阳区', center_lng=116.39, center_lat=40.01, boundary_type='CIRCLE', boundary=WA2,
         boundary_version=2, status='ACTIVE', manager_id=3, description='圆形边界的湿地测试区'),
    dict(id=3, area_no='WA0003', org_id=2, name='山地C', habitat='山地针阔混交林', key_species='普通鵟、大嘴乌鸦、油松',
         region='北京市门头沟区', center_lng=116.068, center_lat=39.963, boundary_type='POLYGON', boundary=WA3,
         boundary_version=1, status='ACTIVE', manager_id=4, description='多边形边界的山地测试区'),
])
ins('area_zone', [
    dict(id=1, zone_no='WA0001-A1', area_id=1, name='A1 西区', boundary_type='RECT', boundary=Z1,
         boundary_version=1, manager_id=3, status='ACTIVE'),
    dict(id=2, zone_no='WA0001-A2', area_id=1, name='A2 东区', boundary_type='RECT', boundary=Z2,
         boundary_version=1, manager_id=3, status='ACTIVE'),
])
ins('area_boundary_version', [
    dict(id=1, area_type='AREA', area_ref_id=1, version=1, boundary=WA1, changed_by=3, remark='初始边界', created_at='2026-10-08 10:00:00'),
    dict(id=2, area_type='ZONE', area_ref_id=1, version=1, boundary=Z1, changed_by=3, remark='初始边界', created_at='2026-10-09 09:30:00'),
    dict(id=3, area_type='ZONE', area_ref_id=2, version=1, boundary=Z2, changed_by=3, remark='初始边界', created_at='2026-10-09 09:31:00'),
    dict(id=4, area_type='AREA', area_ref_id=2, version=1, boundary='{"center":[116.390000,40.010000],"radius":600}', changed_by=3, remark='初始边界', created_at='2026-10-10 14:00:00'),
    dict(id=5, area_type='AREA', area_ref_id=2, version=2, boundary=WA2, changed_by=3, remark='扩展外业范围至 800 米', created_at='2026-10-20 11:00:00'),
    dict(id=6, area_type='AREA', area_ref_id=3, version=1, boundary=WA3, changed_by=4, remark='初始边界', created_at='2026-10-12 16:00:00'),
])

# ---------------------------------------------------------------- 分类与物种
# (中文名, 学名, [门, 纲, 目, 科, 属], 类别, 生境, 形态特征, 简介, 保护等级, 保护等级来源)
PLANTS = [
    ('银杏', 'Ginkgo biloba', ['银杏门', '银杏纲', '银杏目', '银杏科', '银杏属'], '寺庙、公园及石灰岩山地',
     '落叶乔木，叶扇形，叶脉二叉分', '孑遗植物，秋季叶色金黄，是常见园林绿化树种。', 'I级（仅限野生种群）', '《国家重点保护野生植物名录》（2021）'),
    ('油松', 'Pinus tabuliformis', ['松柏门', '松纲', '松目', '松科', '松属'], '山地及干旱阳坡',
     '常绿乔木，针叶二针一束，树皮鳞片状开裂', '华北山地主要造林树种，耐干旱瘠薄。', '', ''),
    ('侧柏', 'Platycladus orientalis', ['松柏门', '松纲', '柏目', '柏科', '侧柏属'], '石灰岩山地、庭院',
     '常绿乔木，小枝扁平，鳞叶交互对生', '北京山区常见常绿树种，寿命长。', '', ''),
    ('国槐', 'Styphnolobium japonicum', ['被子植物门', '双子叶植物纲', '豆目', '豆科', '槐属'], '平原、街道与庭院',
     '落叶乔木，羽状复叶，花黄白色，荚果念珠状', '北京市市树，夏季开花，是重要的蜜源植物。', '', ''),
    ('白蜡', 'Fraxinus chinensis', ['被子植物门', '双子叶植物纲', '唇形目', '木犀科', '白蜡属'], '平原、河岸',
     '落叶乔木，奇数羽状复叶，翅果', '常见行道树，秋季叶色金黄。', '', ''),
    ('元宝枫', 'Acer truncatum', ['被子植物门', '双子叶植物纲', '无患子目', '槭树科', '槭属'], '山地、庭院',
     '落叶乔木，叶掌状五裂，翅果形似元宝', '华北著名秋色叶树种。', '', ''),
    ('加拿大杨', 'Populus canadensis', ['被子植物门', '双子叶植物纲', '金虎尾目', '杨柳科', '杨属'], '平原、渠道两侧',
     '落叶乔木，树干通直，叶三角状卵形', '早期广泛栽培的速生杨树。', '', ''),
    ('旱柳', 'Salix matsudana', ['被子植物门', '双子叶植物纲', '金虎尾目', '杨柳科', '柳属'], '河岸、平原',
     '落叶乔木，枝条直立或斜展，叶披针形', '华北常见柳树，早春先花后叶。', '', ''),
    ('玉兰', 'Yulania denudata', ['被子植物门', '双子叶植物纲', '木兰目', '木兰科', '木兰属'], '庭院、公园',
     '落叶乔木，花大而洁白，先花后叶', '早春观花树种。', '', ''),
    ('榆树', 'Ulmus pumila', ['被子植物门', '双子叶植物纲', '蔷薇目', '榆科', '榆属'], '平原、村旁',
     '落叶乔木，叶卵形，翅果圆形（榆钱）', '适应性强，常见乡土树种。', '', ''),
    ('毛竹', 'Phyllostachys edulis', ['被子植物门', '单子叶植物纲', '禾本目', '禾本科', '刚竹属'], '湿润丘陵',
     '秆高大，竹节明显，叶披针形', '栽培范围最广的大型竹种。', '', ''),
    ('芦苇', 'Phragmites australis', ['被子植物门', '单子叶植物纲', '禾本目', '禾本科', '芦苇属'], '湿地、河岸',
     '多年生草本，秆高 1-3 米，圆锥花序', '湿地典型挺水植物，为鸟类提供栖息地。', '', ''),
    ('香蒲', 'Typha orientalis', ['被子植物门', '单子叶植物纲', '禾本目', '香蒲科', '香蒲属'], '浅水湿地',
     '多年生草本，叶线形，穗状花序形似蜡烛', '常见湿地植物。', '', ''),
    ('莲', 'Nelumbo nucifera', ['被子植物门', '双子叶植物纲', '山龙眼目', '莲科', '莲属'], '池塘、湖泊',
     '多年生水生草本，叶盾状圆形，花大型', '常见水生花卉，根状茎可食。', '', ''),
    ('紫薇', 'Lagerstroemia indica', ['被子植物门', '双子叶植物纲', '桃金娘目', '千屈菜科', '紫薇属'], '庭院、街道',
     '落叶小乔木，树皮光滑，花瓣皱缩', '夏季开花花期长。', '', ''),
]
ANIMALS = [
    ('麻雀', 'Passer montanus', ['脊索动物门', '鸟纲', '雀形目', '雀科', '雀属'], '城市、乡村各类生境',
     '小型鸟类，头顶栗色，脸颊有黑斑', '最常见的伴人鸟类，多成群活动。', '三有', '《国家保护的有重要生态、科学、社会价值的陆生野生动物名录》（2023）'),
    ('喜鹊', 'Pica serica', ['脊索动物门', '鸟纲', '雀形目', '鸦科', '鹊属'], '城市、农田、林地',
     '黑白两色，尾长，翼有蓝绿色光泽', '城市常见鸦科鸟类，巢呈球状。', '三有', '《国家保护的有重要生态、科学、社会价值的陆生野生动物名录》（2023）'),
    ('远东山雀', 'Parus minor', ['脊索动物门', '鸟纲', '雀形目', '山雀科', '山雀属'], '林地、公园',
     '头黑色具白颊斑，背黄绿色，腹中央黑纹', '林间常见小型鸟类，叫声清脆。', '三有', '《国家保护的有重要生态、科学、社会价值的陆生野生动物名录》（2023）'),
    ('大嘴乌鸦', 'Corvus macrorhynchos', ['脊索动物门', '鸟纲', '雀形目', '鸦科', '鸦属'], '山地、城市',
     '通体黑色，嘴粗厚，飞行时翅端呈指状', '市区冬季常见的大型鸦科鸟类。', '三有', '《国家保护的有重要生态、科学、社会价值的陆生野生动物名录》（2023）'),
    ('灰喜鹊', 'Cyanopica cyanus', ['脊索动物门', '鸟纲', '雀形目', '鸦科', '灰喜鹊属'], '林地、公园',
     '头顶黑色，体背灰色，翅尾天蓝色', '北京林地很常见，常成小群活动。', '三有', '《国家保护的有重要生态、科学、社会价值的陆生野生动物名录》（2023）'),
    ('白鹭', 'Egretta garzetta', ['脊索动物门', '鸟纲', '鹈形目', '鹭科', '白鹭属'], '湿地、水田',
     '通体洁白，嘴与脚黑色，趾黄色', '湿地常见涉禽。', '三有', '《国家保护的有重要生态、科学、社会价值的陆生野生动物名录》（2023）'),
    ('绿头鸭', 'Anas platyrhynchos', ['脊索动物门', '鸟纲', '雁形目', '鸭科', '鸭属'], '湖泊、湿地',
     '雄鸟头颈墨绿色，颈部有白环', '最常见的野鸭之一。', '三有', '《国家保护的有重要生态、科学、社会价值的陆生野生动物名录》（2023）'),
    ('小鸊鷉', 'Tachybaptus ruficollis', ['脊索动物门', '鸟纲', '鸊鷉目', '鸊鷉科', '小鸊鷉属'], '湖泊、池塘',
     '体型小巧，繁殖期喉及前颈栗红色', '善于潜水的水鸟。', '三有', '《国家保护的有重要生态、科学、社会价值的陆生野生动物名录》（2023）'),
    ('普通鵟', 'Buteo japonicus', ['脊索动物门', '鸟纲', '鹰形目', '鹰科', '鵟属'], '山地、开阔地',
     '中型猛禽，体色多变，翼下有深色腕斑', '山地常见猛禽，常盘旋于空中。', 'II级', '《国家重点保护野生动物名录》（2021）'),
    ('赤狐', 'Vulpes vulpes', ['脊索动物门', '哺乳纲', '食肉目', '犬科', '狐属'], '山地、农田边缘',
     '体型修长，毛色棕红，尾长而蓬松', '分布最广的犬科动物之一。', '三有', '《国家保护的有重要生态、科学、社会价值的陆生野生动物名录》（2023）'),
    ('东北刺猬', 'Erinaceus amurensis', ['脊索动物门', '哺乳纲', '真盲缺目', '猬科', '猬属'], '庭院、灌丛',
     '体背有棘刺，受惊时蜷成球状', '城市绿地常见的食虫哺乳类。', '三有', '《国家保护的有重要生态、科学、社会价值的陆生野生动物名录》（2023）'),
    ('草兔', 'Lepus tolai', ['脊索动物门', '哺乳纲', '兔形目', '兔科', '兔属'], '农田、荒地',
     '耳长，尾背黑色，体毛沙褐色', '常见的野生兔类。', '三有', '《国家保护的有重要生态、科学、社会价值的陆生野生动物名录》（2023）'),
    ('松鼠', 'Sciurus vulgaris', ['脊索动物门', '哺乳纲', '啮齿目', '松鼠科', '松鼠属'], '针叶林、混交林',
     '耳尖有簇毛，尾长而蓬松，毛色红褐', '以松子、坚果为食。', '三有', '《国家保护的有重要生态、科学、社会价值的陆生野生动物名录》（2023）'),
    ('黑斑侧褶蛙', 'Pelophylax nigromaculatus', ['脊索动物门', '两栖纲', '无尾目', '蛙科', '侧褶蛙属'], '池塘、水田',
     '背侧褶明显，体背有黑斑', '常见蛙类，鸣声洪亮。', '三有', '《国家保护的有重要生态、科学、社会价值的陆生野生动物名录》（2023）'),
    ('红蜻', 'Crocothemis servilia', ['节肢动物门', '昆虫纲', '蜻蜓目', '蜻科', '红蜻属'], '池塘、缓流',
     '雄虫通体红色，翅基部有橙黄色斑', '春秋季最常见的红色蜻蜓。', '', ''),
]

# 分类树：界 → 门 → 纲 → 目 → 科 → 属 → 种
taxa = []
taxon_seq = [100]
taxon_by_path = {}


def taxon(name, sci, rank, parent_id, species_id=None):
    taxon_seq[0] += 1
    node = dict(id=taxon_seq[0], parent_id=parent_id, name=name, scientific_name=sci, taxon_rank=rank,
                source='分类单元按 ITIS / 《中国植物志》体系整理，课程设计演示数据', sort=0, species_id=species_id)
    taxa.append(node)
    return node['id']


KINGDOM = {'PLANT': ('植物界', 'Plantae'), 'ANIMAL': ('动物界', 'Animalia')}
kingdom_id = {k: taxon(v[0], v[1], 'KINGDOM', None) for k, v in KINGDOM.items()}
RANK_CN = ['PHYLUM', 'CLASS', 'ORDER', 'FAMILY', 'GENUS']

species = []
species_taxon = []
for index, (cat, group) in enumerate((('ANIMAL', ANIMALS), ('PLANT', PLANTS))):
    for i, row in enumerate(group):
        name, sci, path, habitat, features, desc, level, level_src = row
        key = (cat, tuple(path))
        if key not in taxon_by_path:
            parent = kingdom_id[cat]
            chain = []
            for depth, (nm) in enumerate(path):
                parent = taxon(nm, sci if depth == 4 else '', RANK_CN[depth], parent)
                chain.append(parent)
            taxon_by_path[key] = chain
        sid = len(species) + 1
        leaf = taxon(name, sci, 'SPECIES', taxon_by_path[key][-1], species_id=sid)
        species.append(dict(id=sid, species_no='SP%04d' % sid, taxon_id=leaf, category=cat, name=name,
                            scientific_name=sci, habitat=habitat, features=features, description=desc,
                            protection_level=level or None, protection_source=level_src or None,
                            source='《中国动物志》' if cat == 'ANIMAL' else '《中国植物志》',
                            status='PUBLISHED', maintainer_id=2, image_attachment_id=None))
        species_taxon.append(taxa[-1])
ins('taxon', taxa)

# 物种图像（同时作为图像样本）
attachments = []
samples = []
audio_kinds = ['bird', 'bird', 'frog', 'insect', 'mammal']
for idx, s in enumerate(species):
    fname = 'sp%02d.png' % s['id']
    draw_species(os.path.join(SEED_DIR, fname), s['name'], s['scientific_name'], s['category'], idx)
    attachments.append(dict(id=1000 + s['id'], stored_name='s%04d.png' % s['id'], original_name=fname,
                            path='seed/' + fname, media_type='IMAGE', content_type='image/png', size=os.path.getsize(os.path.join(SEED_DIR, fname)),
                            uploader_id=2, visibility='PUBLIC'))
    s['image_attachment_id'] = 1000 + s['id']
    samples.append(dict(id=s['id'], sample_no='SMP%04d' % s['id'], attachment_id=1000 + s['id'], species_id=s['id'],
                        media_type='IMAGE', observation_id=None, work_area_id=None, org_id=None, creator_id=2,
                        collected_at='2026-10-%02d 09:00:00' % (idx + 1), source='MANUAL', review_status='PUBLISHED',
                        description=s['name'] + ' 示意图'))
ins('species', species)
ins('species_sample', samples)

# 帖子配图与专家证明材料
post_pics = []
POST_TITLES = ['校园银杏观察记录', '奥林匹克森林公园观鸟笔记', '湿地边的绿头鸭', '这是什么树？求鉴定', '灰喜鹊群观察',
               '秋季叶色观察', '旱柳与柳絮', '莲花池的夏天', '元宝枫的翅果', '林下的蛙鸣']
for i, title in enumerate(POST_TITLES):
    fname = 'post%02d.png' % (i + 1)
    draw_picture(os.path.join(SEED_DIR, fname), title, i)
    aid = 2001 + i
    attachments.append(dict(id=aid, stored_name='p%04d.png' % (i + 1), original_name=fname, path='seed/' + fname,
                            media_type='IMAGE', content_type='image/png', size=os.path.getsize(os.path.join(SEED_DIR, fname)),
                            uploader_id=11 + i % 3, visibility='PUBLIC'))
    post_pics.append(aid)
draw_picture(os.path.join(SEED_DIR, 'proof01.png'), '专业资质证明（示意）', 90)
attachments.append(dict(id=2100, stored_name='proof01.png', original_name='proof01.png', path='seed/proof01.png',
                        media_type='IMAGE', content_type='image/png', size=os.path.getsize(os.path.join(SEED_DIR, 'proof01.png')),
                        uploader_id=8, visibility='PRIVATE'))

# 待鉴定图像样本
pending_pics = []
for i in range(5):
    fname = 'pending%02d.png' % (i + 1)
    draw_picture(os.path.join(SEED_DIR, fname), '待鉴定样本 %d' % (i + 1), 80 + i)
    aid = 2201 + i
    attachments.append(dict(id=aid, stored_name='u%04d.png' % (i + 1), original_name=fname, path='seed/' + fname,
                            media_type='IMAGE', content_type='image/png', size=os.path.getsize(os.path.join(SEED_DIR, fname)),
                            uploader_id=11 + i % 3, visibility='PUBLIC'))

# 音频样本：前 25 份关联动物，后 5 份待鉴定
audios = []
for i in range(30):
    fname = 'audio%02d.wav' % (i + 1)
    if i < 15:
        kind = 'bird'
    elif i < 25:
        kind = audio_kinds[i % len(audio_kinds)]
    else:
        kind = 'wind'
    synth(os.path.join(SEED_DIR, fname), kind, i)
    aid = 3001 + i
    attachments.append(dict(id=aid, stored_name='a%04d.wav' % (i + 1), original_name=fname, path='seed/' + fname,
                            media_type='AUDIO', content_type='audio/wav', size=os.path.getsize(os.path.join(SEED_DIR, fname)),
                            uploader_id=11 + i % 3, visibility='PUBLIC'))
    audios.append(aid)
ins('attachment', attachments)

audio_samples = []
for i, aid in enumerate(audios):
    sid = 31 + i
    if i < 25:
        sp = (i % 15) + 1
        desc = species[sp - 1]['name'] + ' 鸣声示意'
    else:
        sp = None
        desc = '待鉴定声音'
    audio_samples.append(dict(id=sid, sample_no='SMP%04d' % sid, attachment_id=aid, species_id=sp, media_type='AUDIO',
                              observation_id=None, work_area_id=None, org_id=None, creator_id=11 + i % 3,
                              collected_at='2026-11-%02d 07:30:00' % (i % 28 + 1), source='MANUAL',
                              review_status='PUBLISHED', description=desc))
for i in range(5):
    sid = 61 + i
    audio_samples.append(dict(id=sid, sample_no='SMP%04d' % sid, attachment_id=2201 + i, species_id=None,
                              media_type='IMAGE', observation_id=None, work_area_id=None, org_id=None,
                              creator_id=11 + i % 3, collected_at='2026-11-%02d 16:00:00' % (i * 3 + 2),
                              source='OBSERVE', review_status='PENDING', description='待鉴定图像样本'))
ins('species_sample', audio_samples)

# 识图、知音测试文件（不写入数据库，由用户在页面手动上传）
for name, title in (('plant.png', '植物识别测试样张'), ('animal.png', '动物识别测试样张'),
                    ('individual.png', '动物个体比对测试样张'), ('count.png', '无人机目标计数测试样张')):
    draw_picture(os.path.join(IDENT_DIR, name), title, 200 + len(name))
draw_species(os.path.join(IDENT_DIR, 'bird.png'), '待识别鸟类', '示例影像', 'ANIMAL', 77)
synth(os.path.join(IDENT_DIR, 'bird.wav'), 'bird', 41)
synth(os.path.join(IDENT_DIR, 'frog.wav'), 'frog', 42)
synth(os.path.join(IDENT_DIR, 'unknown.wav'), 'wind', 43)
open(os.path.join(IDENT_DIR, 'bad.txt'), 'w', encoding='utf-8').write('格式错误的测试文件：应被类型检查拒绝\n')
open(os.path.join(IDENT_DIR, 'fake.png'), 'wb').write(b'this is not a real png file')

# ---------------------------------------------------------------- 知识实体与关系
entities = [
    ('HABITAT', '城市公园林地', '城市公园、行道树及庭院林地的生境类型'),
    ('HABITAT', '湿地', '湖泊、池塘、河滩等水生环境'),
    ('HABITAT', '山地针阔混交林', '山地上针叶树与阔叶树混生的森林'),
    ('HABITAT', '河岸带', '河流两侧的带状植被'),
    ('FOOD', '植物种子与果实', '松子、浆果、草籽等植物性食物'),
    ('FOOD', '昆虫', '各类昆虫及其幼虫'),
    ('FOOD', '鱼类与水生动物', '鱼、虾、螺等水生动物'),
    ('FOOD', '水生植物', '挺水、浮水及沉水植物'),
    ('BEHAVIOR', '留鸟', '全年居留于同一地区不迁徙'),
    ('BEHAVIOR', '冬候鸟', '冬季迁来越冬的鸟类'),
    ('THREAT', '栖息地破碎化', '生境被分割导致物种隔离'),
    ('GUIDE', '影像采集指南', '拍摄物种时应注意的光线、角度与元数据'),
    ('GUIDE', '观察记录提交指南', '如何提交有效、可复核的野外观察记录'),
    ('GUIDE', '野外安全须知', '野外调查的人身安全与生态保护要求'),
]
ins('knowledge_entity', [dict(id=i + 1, entity_type=e[0], name=e[1], summary=e[2],
                              source='森知平台编辑部整理') for i, e in enumerate(entities)])

# 关系：(主体物种名, 关系类型, 客体实体名)
REL = [
    ('麻雀', 'HABITAT', '城市公园林地'), ('远东山雀', 'HABITAT', '城市公园林地'), ('灰喜鹊', 'HABITAT', '城市公园林地'),
    ('大嘴乌鸦', 'HABITAT', '山地针阔混交林'), ('油松', 'HABITAT', '山地针阔混交林'), ('赤狐', 'HABITAT', '山地针阔混交林'),
    ('松鼠', 'HABITAT', '山地针阔混交林'), ('白鹭', 'HABITAT', '湿地'), ('绿头鸭', 'HABITAT', '湿地'),
    ('小鸊鷉', 'HABITAT', '湿地'), ('芦苇', 'HABITAT', '湿地'), ('香蒲', 'HABITAT', '湿地'),
    ('红蜻', 'HABITAT', '湿地'), ('旱柳', 'HABITAT', '河岸带'),
    ('麻雀', 'FOOD', '植物种子与果实'), ('远东山雀', 'FOOD', '昆虫'), ('灰喜鹊', 'FOOD', '昆虫'),
    ('松鼠', 'FOOD', '植物种子与果实'), ('白鹭', 'FOOD', '鱼类与水生动物'), ('绿头鸭', 'FOOD', '水生植物'),
    ('小鸊鷉', 'FOOD', '鱼类与水生动物'), ('红蜻', 'FOOD', '昆虫'), ('黑斑侧褶蛙', 'FOOD', '昆虫'),
    ('灰喜鹊', 'RELATED', '喜鹊'), ('芦苇', 'RELATED', '香蒲'), ('旱柳', 'RELATED', '加拿大杨'),
    ('麻雀', 'BEHAVIOR', '留鸟'), ('绿头鸭', 'BEHAVIOR', '冬候鸟'), ('赤狐', 'BEHAVIOR', '留鸟'),
]
sp_index = {s['name']: s['id'] for s in species}
en_index = {e[1]: i + 1 for i, e in enumerate(entities)}
def relation_row(i, r):
    # 客体可以是知识实体，也可以是另一个物种
    is_species = r[2] in sp_index
    return dict(id=i + 1, subject_type='SPECIES', subject_id=sp_index[r[0]], relation_type=r[1],
                object_type='SPECIES' if is_species else 'ENTITY',
                object_id=sp_index[r[2]] if is_species else en_index[r[2]],
                source='依据物种档案整理', status='PUBLISHED')


ins('knowledge_relation', [relation_row(i, r) for i, r in enumerate(REL)])

# ---------------------------------------------------------------- 问答样例
qa = []
for s in species[:10]:
    qa.append(('SPECIES', s['name'] + ',特征,形态,长什么样,怎么认', s['name'] + '有什么特征？',
               '根据图鉴档案，%s（%s）的主要特征是：%s。多见于%s。' % (s['name'], s['scientific_name'], s['features'], s['habitat']),
               s['id'], None))
for name, kws, question, answer, sp_name in [
    ('IMAGE', '拍照,照片,影像,拍摄,上传图片', '野外拍摄物种照片有哪些要求？',
     '尽量在自然光下拍摄，包含整体与局部特写（叶、花、果或头部），保持画面清晰，保留拍摄时间和位置信息，不对图像做改变物种特征的修改。', None),
    ('IMAGE', '识别,识图,上传多大,格式', '识图功能支持哪些图片格式和大小？',
     '识图支持 JPG、JPEG、PNG 格式，单张不超过 10MB；上传后系统创建识别任务并返回候选物种及示例置信度，结果标注为模拟结果。', None),
    ('IMAGE', '无人机,计数,目标', '无人机目标计数任务会返回什么？',
     '计数任务会返回目标数量和矩形框坐标，可在结果基础上进行人工校正。课设阶段该结果由模拟接口生成，会明确标注来源。', None),
    ('OBSERVE', '观察记录,提交,有效的,怎么提交', '如何提交有效的野外观察记录？',
     '有效的观察记录应包含：观察日期、生境、数量、行为说明，以及尽可能清晰的影像或声音样本；位置可通过 GPS、地图选点或手工输入获得，并注明来源。物种不确定时可标记“待鉴定”并申请专家复核。', None),
    ('OBSERVE', '待鉴定,不确定,暂定名', '不认识物种时观察记录怎么填？',
     '物种不确定时可标记“待鉴定”，填写暂定名并说明特征，不要为完成任务强填物种；可同时提交专家复核，由专家给出确认、需补充材料或暂不能确定的结论。', None),
    ('OBSERVE', '专家复核,请专家确认,复核', '如何申请专家复核？',
     '在观察记录或识别结果详情中点击“请专家确认”，填写观察背景后提交；专家处理后会分别保留机器建议与专家结论，可在记录中查看处理状态和意见。', None),
    ('OBSERVE', 'gps,定位,坐标,精度', '野外采集时 GPS 定位失败怎么办？',
     '权限拒绝、超时或精度不足时系统会说明原因并保留草稿，可以刷新重试，也可以手工输入或地图补位并填写原因；人工补位不会标记为 GPS 实测或自动到达成功。', None),
    ('PLATFORM', '注册,登录,密码,忘记密码', '忘记密码了怎么办？',
     '在登录页选择“重置密码”，输入用户名并回答注册时设置的安全问题，验证通过后即可设置新密码。', None),
    ('PLATFORM', '注册,账号,专家,申请', '如何成为平台专家？',
     '注册用户可在“专家申请”中提交专业方向和证明材料，管理员审核通过后账号获得专家权限，可进入专家工作台处理分派的鉴定与问答。', None),
    ('PLATFORM', '任务,分派,接收,验收', '调查任务的流程是怎样的？',
     '任务由单位管理者在作业区内创建并发布，作业人员接收后开始执行，到点核验并采集观察，提交后进入待验收，由单位管理者核验通过或退回补正。', None),
]:
    qa.append((name, kws, question, answer, sp_name, en_index['影像采集指南'] if name == 'IMAGE' else
               en_index['观察记录提交指南'] if name == 'OBSERVE' else None))
ins('qa_topic', [dict(id=i + 1, topic=t[0], keywords=t[1], question=t[2], answer=t[3], species_id=t[4], entity_id=t[5])
                 for i, t in enumerate(qa)])

# ---------------------------------------------------------------- 专家与问答
ins('expert_profile', [
    dict(id=1, user_id=8, direction='植物', bio='植物分类学方向，擅长木本植物鉴定', proof_attachment_id=2100,
         status='APPROVED', review_opinion='材料齐全', reviewer_id=2, reviewed_at='2026-11-22 10:00:00'),
    dict(id=2, user_id=9, direction='鸟类', bio='鸟类学与声学监测方向', proof_attachment_id=2100,
         status='APPROVED', review_opinion='材料齐全', reviewer_id=2, reviewed_at='2026-11-22 10:05:00'),
    dict(id=3, user_id=10, direction='兽类', bio='兽类生态学与红外相机调查', proof_attachment_id=2100,
         status='APPROVED', review_opinion='材料齐全', reviewer_id=2, reviewed_at='2026-11-23 09:00:00'),
    dict(id=4, user_id=13, direction='植物', bio='植物学爱好者，申请成为专家', proof_attachment_id=2100,
         status='PENDING', review_opinion=None, reviewer_id=None, reviewed_at=None),
])
questions = [
    # id, 提问人, 专家, 方向, 标题, 状态, 公开, 物种, 回复列表[(作者, 类型, 内容)]
    (1, 11, 8, '植物', '如何判断这株植物的主要特征', 'ANSWERED', 1, 16,
     [(8, 'REQUEST', '请补充叶片背面和叶缘的照片，以便判断。'), (11, 'SUPPLEMENT', '已补充叶片背面照片。'),
      (8, 'REPLY', '叶扇形、叶脉二叉分，是银杏的典型特征，可以确认是银杏。')]),
    (2, 12, 9, '鸟类', '公园水面上这只深色的小鸟是什么', 'ANSWERED', 1, 8,
     [(9, 'REPLY', '体型小巧、繁殖期喉部栗红色，判断为小鸊鷉。')]),
    (3, 11, None, '鸟类', '清晨小区里反复的清脆叫声是什么鸟', 'WAIT_ASSIGN', 0, None, []),
    (4, 12, 9, '鸟类', '如何区分喜鹊与灰喜鹊', 'WAIT_ACCEPT', 1, 2,
     []),
    (5, 13, 8, '植物', '路边成串的荚果是哪种树', 'PROCESSING', 0, 4,
     []),
    (6, 11, 10, '兽类', '小区夜里翻动垃圾的小动物是不是刺猬', 'WAIT_SUPPLEMENT', 0, 11,
     [(10, 'REQUEST', '请补充照片或活动时间等背景说明。')]),
    (7, 12, None, '植物', '元宝枫和五角枫怎么区分', 'WAIT_ASSIGN', 0, 6, []),
    (8, 13, 9, '鸟类', '湿地里白色长嘴长腿的是白鹭吗', 'ANSWERED', 1, 6,
     [(9, 'REPLY', '通体洁白、趾黄色，符合白鹭特征。')]),
    (9, 11, 10, '兽类', '山上看到的红色狐狸是赤狐吗', 'CLOSED', 0, 10,
     [(10, 'REPLY', '毛色棕红、尾尖白色，是赤狐。')]),
    (10, 12, 8, '植物', '如何判断这株植物的主要特征（二）', 'ANSWERED', 1, 18,
     [(8, 'REPLY', '羽状复叶、荚果念珠状，为国槐。')]),
]
ins('expert_question', [dict(id=q[0], question_no='QT2026%04d' % q[0], user_id=q[1], expert_id=q[2], direction=q[3],
                             title=q[4], background='在野外观察时遇到，想请专家帮忙判断。', species_id=q[7],
                             observation_id=None, status=q[5], is_public=q[6], created_at='2026-11-%02d 15:00:00' % (q[0] + 5))
                        for q in questions])
replies = []
for question in questions:
    for j, (author, kind, text) in enumerate(question[8]):
        replies.append(dict(id=len(replies) + 1, question_id=question[0], author_id=author, reply_type=kind, content=text,
                            created_at='2026-11-%02d 17:%02d:00' % (question[0] + 5, 10 * j + j)))
ins('expert_reply', replies)

# ---------------------------------------------------------------- 社区
posts = [
    (1, 11, 'NOTE', POST_TITLES[0], 'PUBLISHED', 16), (2, 12, 'NOTE', POST_TITLES[1], 'PUBLISHED', 5),
    (3, 12, 'NOTE', POST_TITLES[2], 'PUBLISHED', 7), (4, 13, 'ID_HELP', POST_TITLES[3], 'PUBLISHED', None),
    (5, 11, 'NOTE', POST_TITLES[4], 'PUBLISHED', 5), (6, 12, 'SCIENCE', POST_TITLES[5], 'PUBLISHED', 6),
    (7, 13, 'SCIENCE', POST_TITLES[6], 'PUBLISHED', 8), (8, 11, 'NOTE', POST_TITLES[7], 'PUBLISHED', 14),
    (9, 12, 'SCIENCE', POST_TITLES[8], 'PENDING', 6), (10, 13, 'NOTE', POST_TITLES[9], 'DRAFT', 13),
]
POST_BODY = {
    'NOTE': '今天在户外做了观察，记录到该物种的活动情况。天气晴，光线良好，拍摄了若干照片并记录了生境。',
    'SCIENCE': '这是一篇科普分享，介绍该物种的识别要点、生境与观察注意事项。资料来源：《中国植物志》及相关图鉴。',
    'ID_HELP': '拍到一株植物但不认识，叶片和树皮特征如图，希望有老师能帮忙鉴定，感谢！',
}
ins('post', [dict(id=p[0], author_id=p[1], category=p[2], title=p[3], content=POST_BODY[p[2]] + '（测试内容）',
                  status=p[4], observation_id=None, review_opinion='等待审核' if p[4] == 'PENDING' else None,
                  published_at='2026-11-%02d 12:00:00' % (p[0] + 3) if p[4] == 'PUBLISHED' else None,
                  created_at='2026-11-%02d 12:00:00' % (p[0] + 3))
             for p in posts])
ins('file_relation', [dict(id=i + 1, biz_type='POST', biz_id=i + 1, attachment_id=pic) for i, pic in enumerate(post_pics)])
ins('comment', [
    dict(id=1, post_id=1, user_id=12, content='银杏叶确实很漂亮，请问在哪个位置看到的？', status='PUBLISHED', created_at='2026-11-05 13:00:00'),
    dict(id=2, post_id=1, user_id=11, content='在学校东门内侧的一排行道树。', status='PUBLISHED', created_at='2026-11-05 13:10:00'),
    dict(id=3, post_id=2, user_id=13, content='学到了，下次也去看看。', status='PUBLISHED', created_at='2026-11-06 09:00:00'),
    dict(id=4, post_id=4, user_id=8, content='叶形和果实很像是国槐，可以再拍一张荚果特写。', status='PUBLISHED', created_at='2026-11-08 10:00:00'),
    dict(id=5, post_id=3, user_id=11, content='绿头鸭雄鸟的头是绿色的，很好认。', status='PUBLISHED', created_at='2026-11-07 16:00:00'),
])
ins('post_like', [dict(id=1, post_id=1, user_id=12), dict(id=2, post_id=1, user_id=13), dict(id=3, post_id=2, user_id=11),
                  dict(id=4, post_id=2, user_id=13), dict(id=5, post_id=3, user_id=11), dict(id=6, post_id=5, user_id=12)])
ins('content_review', [
    dict(id=1, target_type='POST', target_id=1, reviewer_id=2, action='APPROVE', opinion='内容完整', created_at='2026-11-04 12:10:00'),
    dict(id=2, target_type='POST', target_id=2, reviewer_id=2, action='APPROVE', opinion='内容完整', created_at='2026-11-05 12:10:00'),
    dict(id=3, target_type='POST', target_id=9, reviewer_id=2, action='REJECT', opinion='科普文章需补充资料来源', created_at='2026-11-12 09:00:00'),
    dict(id=4, target_type='EXPERT_PROFILE', target_id=1, reviewer_id=2, action='APPROVE', opinion='材料齐全', created_at='2026-11-22 10:00:00'),
])
ins('report', [dict(id=1, target_type='POST', target_id=4, reporter_id=12, reason='疑似广告内容', status='PENDING',
                    created_at='2026-11-15 08:00:00')])
ins('announcement', [
    dict(id=1, title='平台测试账号说明', content='演示账号见部署说明，口令均为 123456。识别与问答结果为模拟结果。', created_by=1,
         published_at='2026-11-25 09:00:00'),
    dict(id=2, title='关于生态保护与数据隐私的提示', content='公开页面仅展示模糊化位置；请勿在观察记录中填写濒危物种的精确位置。', created_by=2,
         published_at='2026-11-28 09:00:00'),
])

# ---------------------------------------------------------------- 收藏、修改建议
ins('favorite', [dict(id=i + 1, user_id=u, species_id=s, created_at='2026-11-%02d 10:00:00' % (i + 1))
                 for i, (u, s) in enumerate([(11, 16), (11, 1), (12, 5), (12, 7), (13, 1), (13, 6), (5, 2), (8, 16)])])
ins('species_change', [
    dict(id=1, species_id=16, proposer_id=8, field_name='features', old_value=PLANTS[0][5],
         new_value='落叶乔木，叶扇形，叶脉二叉分；球果种子俗称白果', reason='补充种子俗称', status='PENDING'),
    dict(id=2, species_id=3, proposer_id=8, field_name='habitat', old_value=PLANTS[2][5],
         new_value='石灰岩山地、庭院', reason='修正描述', status='APPROVED', review_opinion='同意', reviewer_id=2,
         reviewed_at='2026-11-26 10:00:00'),
])

# ---------------------------------------------------------------- 识别任务与结果
ins('identify_task', [
    dict(id=1, task_no='ID2611200010', user_id=11, task_type='PLANT', attachment_id=1000 + 16, mode='SIMULATED',
         status='SUCCESS', request_time='2026-11-20 10:00:00', finish_time='2026-11-20 10:00:01'),
    dict(id=2, task_no='ID2611200011', user_id=12, task_type='ANIMAL', attachment_id=1000 + 2, mode='SIMULATED',
         status='SUCCESS', request_time='2026-11-21 11:00:00', finish_time='2026-11-21 11:00:01'),
    dict(id=3, task_no='ID2611210012', user_id=11, task_type='AUDIO', attachment_id=3001, mode='SIMULATED',
         status='SUCCESS', request_time='2026-11-21 12:00:00', finish_time='2026-11-21 12:00:02'),
    dict(id=4, task_no='ID2611210013', user_id=13, task_type='COUNT', attachment_id=2001, mode='SIMULATED',
         status='FAILED', request_time='2026-11-21 13:00:00', finish_time='2026-11-21 13:00:01',
         error_msg='模拟接口超时：示例异常，可重新提交'),
    dict(id=5, task_no='ID2611210014', user_id=12, task_type='INDIVIDUAL', attachment_id=1000 + 10, mode='SIMULATED',
         status='SUCCESS', request_time='2026-11-22 09:00:00', finish_time='2026-11-22 09:00:01'),
])
ins('identify_result', [
    dict(id=1, task_id=1, rank_no=1, species_id=16, individual_no=None, target_count=None, boxes=None, score=0.9210, label='银杏',
         result_source='模拟结果：按样张编号返回预设候选'),
    dict(id=2, task_id=1, rank_no=2, species_id=18, individual_no=None, target_count=None, boxes=None, score=0.4120, label='国槐',
         result_source='模拟结果：按样张编号返回预设候选'),
    dict(id=3, task_id=2, rank_no=1, species_id=2, individual_no=None, target_count=None, boxes=None, score=0.8830, label='喜鹊',
         result_source='模拟结果：按样张编号返回预设候选'),
    dict(id=4, task_id=3, rank_no=1, species_id=1, individual_no=None, target_count=None, boxes=None, score=0.7650, label='麻雀',
         result_source='模拟结果：按音频时长频段返回预设候选'),
    dict(id=5, task_id=5, rank_no=1, species_id=None, individual_no='IND-0007', target_count=None, boxes=None, score=0.6900, label='个体 IND-0007',
         result_source='模拟结果：返回样本库个体编号'),
])

# ---------------------------------------------------------------- 观察记录
OBS = [
    # 记录人, 物种, 日期, 任务, 点位, 状态, 公开范围, 位置来源, 作业区
    (11, 16, '2026-11-04', None, None, 'APPROVED', 'FUZZY', 'GPS', None),
    (12, 5, '2026-11-05', None, None, 'APPROVED', 'FUZZY', 'MAP', None),
    (12, 7, '2026-11-06', None, None, 'APPROVED', 'FUZZY', 'GPS', None),
    (11, 5, '2026-11-08', None, None, 'SUBMITTED', 'FUZZY', 'GPS', None),
    (13, 11, '2026-11-10', None, None, 'SUBMITTED', 'FUZZY', 'MANUAL', None),
    (11, None, '2026-11-11', None, None, 'DRAFT', 'PRIVATE', 'GPS', None),
    (5, 2, '2026-11-18', 3, 6, 'APPROVED', 'FUZZY', 'GPS', 2),
    (5, 6, '2026-11-18', 3, 7, 'APPROVED', 'FUZZY', 'GPS', 2),
    (5, 8, '2026-11-19', 3, 8, 'SUBMITTED', 'FUZZY', 'GPS', 2),
    (5, 13, '2026-11-19', 3, 9, 'NEED_FIX', 'FUZZY', 'MAP', 2),
    (5, 2, '2026-11-22', 1, 1, 'APPROVED', 'FUZZY', 'GPS', 1),
    (5, 3, '2026-11-22', 1, 2, 'SUBMITTED', 'FUZZY', 'GPS', 1),
    (6, 4, '2026-11-25', 2, 4, 'SUBMITTED', 'FUZZY', 'GPS', 1),
    (7, 9, '2026-11-26', 4, 9, 'APPROVED', 'FUZZY', 'GPS', 3),
    (7, 10, '2026-11-26', 4, 10, 'APPROVED', 'FUZZY', 'GPS', 3),
    (7, 4, '2026-11-27', 4, 11, 'APPROVED', 'FUZZY', 'GPS', 3),
    (12, 1, '2026-11-28', None, None, 'APPROVED', 'FUZZY', 'GPS', None),
    (13, 3, '2026-11-28', None, None, 'SUBMITTED', 'FUZZY', 'GPS', None),
    (11, 6, '2026-11-29', None, None, 'DRAFT', 'PRIVATE', 'GPS', None),
    (5, None, '2026-11-30', 3, 10, 'NEED_FIX', 'FUZZY', 'MANUAL', 2),
]
observations = []
for i, (uid, sp, date, task, point, status, scope, src, area) in enumerate(OBS):
    s = species[sp - 1] if sp else None
    observations.append(dict(
        id=i + 1, observe_no='OB%04d' % (i + 1), user_id=uid, org_id=1 if uid in (5, 6) else (2 if uid == 7 else None),
        task_id=task, work_area_id=area, zone_id=1 if task in (1,) else (2 if task == 2 else None), point_id=point,
        plan_version=1 if task else None, species_id=sp,
        tentative_name=None if sp else ('某种越冬的小型鸟类' if i == 5 else '生境中的不明声音来源'),
        observe_date=date, habitat='城市林地' if (sp is None or species[sp - 1]['category'] == 'PLANT') else '湿地',
        quantity=1 + i % 4, behavior='觅食' if i % 3 == 0 else ('鸣叫' if i % 3 == 1 else '休息'),
        description='观察记录测试数据：%s，共记录 %d 个个体或痕迹。' % (s['name'] if s else '待鉴定对象', 1 + i % 4),
        longitude=round(116.19 + (i % 7) * 0.0015, 6), latitude=round(39.955 + (i % 5) * 0.0012, 6),
        coord_sys='WGS84', location_source=src, accuracy_m=6.5 + i, located_at=date + ' 08:30:00',
        manual_reason='定位信号弱，按现场参照物手工标注' if src == 'MANUAL' else None,
        status=status, review_comment='请补充清晰的照片' if status == 'NEED_FIX' else None, public_scope=scope,
        identify_task_id=1 if i == 0 else None, created_at=date + ' 09:00:00'))
ins('observation', observations)
ins('observation_attachment', [
    dict(id=1, observation_id=7, sample_id=3), dict(id=2, observation_id=8, sample_id=7),
    dict(id=3, observation_id=11, sample_id=3), dict(id=4, observation_id=12, sample_id=4),
    dict(id=5, observation_id=14, sample_id=10), dict(id=6, observation_id=1, sample_id=16),
])
ins('verification', [
    dict(id=1, target_type='IDENTIFY', target_id=1, expert_id=8, conclusion='CONFIRMED', species_id=16,
         opinion='叶形特征明显，确认为银杏。', created_at='2026-11-21 10:00:00'),
    dict(id=2, target_type='OBSERVATION', target_id=7, expert_id=9, conclusion='CONFIRMED', species_id=2,
         opinion='羽色与尾型符合灰喜鹊。', created_at='2026-11-19 14:00:00'),
    dict(id=3, target_type='OBSERVATION', target_id=10, expert_id=9, conclusion='NEED_MATERIAL', species_id=None,
         opinion='距离较远，请补充清晰照片。', created_at='2026-11-20 09:00:00'),
    dict(id=4, target_type='OBSERVATION', target_id=6, expert_id=10, conclusion='UNCERTAIN', species_id=None,
         opinion='现有材料不足，暂不能确定。', created_at='2026-11-12 15:00:00'),
])
# 观察产生的样本归属
out.append('UPDATE species_sample SET observation_id = 7 WHERE id = 3;')
out.append('UPDATE species_sample SET observation_id = 8 WHERE id = 7;')
out.append('UPDATE species_sample SET observation_id = 14 WHERE id = 10;')

# ---------------------------------------------------------------- 调查任务
TASKS = [
    dict(id=1, task_no='T-001', project_id=1, area_id=1, zone_id=1, exec_type='GROUND', target_species_id=3,
         goal='完成 A1 西区三个走查点的物种观察', priority='HIGH', start_time='2026-12-05 08:00:00', end_time='2026-12-10 18:00:00',
         leader_id=3, executor_id=5, exec_scope='ZONE', task_boundary=Z1, material_requirement='每个走查点至少 1 张照片',
         status='IN_PROGRESS', plan_version=1, created_by=3),
    dict(id=2, task_no='T-002', project_id=1, area_id=1, zone_id=2, exec_type='DRONE', target_species_id=None,
         goal='A2 东区无人机普查，统计树木株数', priority='NORMAL', start_time='2026-12-08 08:00:00', end_time='2026-12-12 18:00:00',
         leader_id=3, executor_id=6, exec_scope='ZONE', task_boundary=Z2, material_requirement='原始影像按架次上传',
         status='WAIT_ACCEPT', plan_version=1, created_by=3),
    dict(id=3, task_no='T-003', project_id=1, area_id=2, zone_id=None, exec_type='GROUND', target_species_id=7,
         goal='湿地 B 水鸟同步计数', priority='NORMAL', start_time='2026-11-16 08:00:00', end_time='2026-11-30 18:00:00',
         leader_id=3, executor_id=5, exec_scope='WHOLE', task_boundary=None, material_requirement='每个点至少 2 张照片、1 段音频',
         status='WAIT_ACCEPTANCE', plan_version=1, created_by=3),
    dict(id=4, task_no='T-004', project_id=2, area_id=3, zone_id=None, exec_type='DRONE', target_species_id=9,
         goal='山地 C 越冬鸟类航拍巡查', priority='LOW', start_time='2026-11-20 08:00:00', end_time='2026-11-28 18:00:00',
         leader_id=4, executor_id=7, exec_scope='WHOLE', task_boundary=None, material_requirement='记录每个架次的起止时间',
         status='COMPLETED', plan_version=1, created_by=4),
    dict(id=5, task_no='T-005', project_id=1, area_id=1, zone_id=None, exec_type='GROUND', target_species_id=None,
         goal='林地 A 补充调查（草稿）', priority='NORMAL', start_time='2026-12-15 08:00:00', end_time='2026-12-18 18:00:00',
         leader_id=3, executor_id=5, exec_scope='WHOLE', task_boundary=None, material_requirement='至少 1 张照片',
         status='DRAFT', plan_version=0, created_by=3),
]
ins('field_task', TASKS)
POINTS = [
    # id, 任务, 类型, 名称, 序号, 经度, 纬度, 必到, 半径, 最少照片, 最少音频, 说明
    (1, 1, 'VISIT', 'A01', 1, 116.1912, 39.9512, 1, 100, 1, 0, '林缘起点'),
    (2, 1, 'VISIT', 'A02', 2, 116.1928, 39.9538, 1, 100, 1, 0, '林中空地'),
    (3, 1, 'VISIT', 'A03', 3, 116.1942, 39.9558, 1, 100, 1, 0, '北侧红点'),
    (4, 2, 'TAKEOFF', '起降点', 1, 116.1958, 39.9508, 1, 30, 0, 0, '东区东南角空地'),
    (5, 2, 'LINE', '样线 L1', 2, None, None, 0, 30, 0, 0, '自南向北往返'),
    (6, 3, 'VISIT', 'B01', 1, 116.3872, 40.0084, 1, 80, 2, 1, '西侧浅滩'),
    (7, 3, 'VISIT', 'B02', 2, 116.3915, 40.0112, 1, 80, 2, 1, '北侧芦苇荡'),
    (8, 3, 'VISIT', 'B03', 3, 116.3936, 40.0081, 1, 80, 2, 1, '东侧开阔水面'),
    (9, 3, 'VISIT', 'B04', 4, 116.3896, 40.0136, 1, 80, 2, 1, '东北角'),
    (10, 3, 'VISIT', 'B05', 5, 116.3864, 40.0128, 0, 80, 1, 0, '西北角（非必到）'),
    (11, 4, 'TAKEOFF', '起降点', 1, 116.0620, 39.9525, 1, 30, 0, 0, '山脚空地'),
    (12, 4, 'LINE', '样线 M1', 2, None, None, 0, 30, 0, 0, '沿山脊自西向东'),
    (13, 4, 'LINE', '样线 M2', 3, None, None, 0, 30, 0, 0, '沿山谷自东向西'),
]
LINES = {5: '[[116.1958,39.9508],[116.1958,39.9535],[116.1985,39.9535],[116.1985,39.9565]]',
         12: '[[116.0550,39.9555],[116.0680,39.9660],[116.0830,39.9620]]',
         13: '[[116.0860,39.9720],[116.0720,39.9640],[116.0600,39.9580]]'}
ins('task_point', [dict(id=p[0], task_id=p[1], point_type=p[2], name=p[3], seq=p[4], longitude=p[5], latitude=p[6],
                        line_coords=LINES.get(p[0]), must_arrive=p[7], arrive_radius=p[8], min_photos=p[9],
                        min_audios=p[10], note=p[11]) for p in POINTS])


def snapshot(task_id, area_boundary, zone_boundary, area_version, point_ids):
    import json
    pts = [p for p in POINTS if p[0] in point_ids]
    return json.dumps({
        'taskId': task_id, 'areaBoundary': area_boundary, 'zoneBoundary': zone_boundary,
        'areaBoundaryVersion': area_version,
        'points': [{'id': p[0], 'name': p[3], 'type': p[2], 'longitude': p[5], 'latitude': p[6],
                    'mustArrive': bool(p[7]), 'arriveRadius': p[8], 'minPhotos': p[9], 'minAudios': p[10],
                    'line': json.loads(LINES[p[0]]) if p[0] in LINES else None} for p in pts],
    }, ensure_ascii=False)


ins('task_plan_version', [
    dict(id=1, task_id=1, version=1, snapshot=snapshot(1, WA1, Z1, 1, [1, 2, 3]), published_by=3, published_at='2026-12-04 17:00:00'),
    dict(id=2, task_id=2, version=1, snapshot=snapshot(2, WA1, Z2, 1, [4, 5]), published_by=3, published_at='2026-12-07 09:00:00'),
    dict(id=3, task_id=3, version=1, snapshot=snapshot(3, WA2, None, 2, [6, 7, 8, 9, 10]), published_by=3, published_at='2026-11-15 17:00:00'),
    dict(id=4, task_id=4, version=1, snapshot=snapshot(4, WA3, None, 1, [11, 12, 13]), published_by=4, published_at='2026-11-19 17:00:00'),
])
ins('point_visit', [
    dict(id=1, task_id=3, point_id=6, user_id=5, longitude=116.3870, latitude=40.0083, accuracy_m=5.5,
         located_at='2026-11-18 08:32:00', location_source='GPS', distance_m=18.6, in_scope=1, arrived=1),
    dict(id=2, task_id=3, point_id=7, user_id=5, longitude=116.3914, latitude=40.0111, accuracy_m=7.0,
         located_at='2026-11-18 09:10:00', location_source='GPS', distance_m=13.9, in_scope=1, arrived=1),
    dict(id=3, task_id=3, point_id=8, user_id=5, longitude=116.3933, latitude=40.0080, accuracy_m=4.2,
         located_at='2026-11-19 08:05:00', location_source='GPS', distance_m=25.7, in_scope=1, arrived=1),
    dict(id=4, task_id=3, point_id=9, user_id=5, longitude=116.3892, latitude=40.0132, accuracy_m=95.0,
         located_at='2026-11-19 10:40:00', location_source='MANUAL', distance_m=48.9, in_scope=1, arrived=0,
         manual_reason='树冠遮挡导致定位精度不足，按现场参照物人工补位'),
    dict(id=5, task_id=1, point_id=1, user_id=5, longitude=116.1911, latitude=39.9513, accuracy_m=6.0,
         located_at='2026-12-05 08:40:00', location_source='GPS', distance_m=14.0, in_scope=1, arrived=1),
    dict(id=6, task_id=1, point_id=2, user_id=5, longitude=116.1929, latitude=39.9537, accuracy_m=6.8,
         located_at='2026-12-05 09:30:00', location_source='GPS', distance_m=14.0, in_scope=1, arrived=1),
])
ins('task_exception', [
    dict(id=1, task_id=3, point_id=9, user_id=5, type='MANUAL', reason='树冠遮挡导致定位精度不足',
         status='PENDING', created_at='2026-11-19 10:45:00'),
])
ins('task_sortie', [
    dict(id=1, sortie_no='SR2026112101', task_id=4, user_id=7, start_time='2026-11-21 09:00:00', end_time='2026-11-21 09:28:00',
         description='沿样线 M1 巡查，天气晴', exception=None),
    dict(id=2, sortie_no='SR2026112202', task_id=4, user_id=7, start_time='2026-11-22 10:00:00', end_time='2026-11-22 10:31:00',
         description='沿样线 M2 巡查', exception='风力增大，提前 5 分钟返航'),
])
ins('file_relation', [dict(id=20, biz_type='SORTIE', biz_id=1, attachment_id=2002),
                      dict(id=21, biz_type='SORTIE', biz_id=2, attachment_id=2005)])
ins('acceptance', [
    dict(id=1, task_id=4, reviewer_id=4, conclusion='PASS', opinion='架次记录与影像完整，同意归档', created_at='2026-11-28 16:00:00'),
])

# ---------------------------------------------------------------- 会话与通知、日志
ins('chat_session', [dict(id=1, user_id=11, title='如何提交有效的野外观察记录', created_at='2026-11-29 20:00:00'),
                     dict(id=2, user_id=12, title='银杏有什么特征', created_at='2026-11-30 09:00:00')])
msgs = [
    (1, 1, 'USER', '如何提交有效的野外观察记录', None),
    (2, 1, 'ASSISTANT', qa[13][3], 'RULE_MATCH'),
    (3, 2, 'USER', '银杏有什么特征？', None),
    (4, 2, 'ASSISTANT', qa[0][3], 'SPECIES_MATCH'),
]
ins('chat_message', [dict(id=m[0], session_id=m[1], role=m[2], content=m[3], answer_mode=m[4],
                          created_at='2026-11-29 20:0%d:00' % m[0]) for m in msgs])
ins('answer_reference', [
    dict(id=1, message_id=2, target_type='ENTITY', target_id=en_index['观察记录提交指南'], note='关联的观察指南'),
    dict(id=2, message_id=4, target_type='SPECIES', target_id=16, note='银杏档案'),
])
ins('notification', [
    dict(id=1, receiver_id=9, sender_id=2, biz_type='EXPERT_ASSIGN', biz_id=4, content='有新的专家问题待接收：如何区分喜鹊与灰喜鹊', is_read=0, created_at='2026-11-20 09:00:00'),
    dict(id=2, receiver_id=11, sender_id=8, biz_type='SUPPLEMENT', biz_id=1, content='专家请补充问题「如何判断这株植物的主要特征」的材料', is_read=1, created_at='2026-11-08 10:00:00'),
    dict(id=3, receiver_id=11, sender_id=8, biz_type='REPLY', biz_id=1, content='您的问题「如何判断这株植物的主要特征」已有专家答复', is_read=0, created_at='2026-11-10 10:00:00'),
    dict(id=4, receiver_id=12, sender_id=2, biz_type='COMMUNITY_REVIEW', biz_id=9, content='您的分享《元宝枫的翅果》已进入审核', is_read=0, created_at='2026-11-12 12:00:00'),
    dict(id=5, receiver_id=5, sender_id=3, biz_type='ACCEPT', biz_id=3, content='任务 T-003 有 1 条观察记录被退回补正', is_read=0, created_at='2026-11-20 09:00:00'),
])
ins('operation_log', [
    dict(id=1, operator_id=3, operator_name='chenbai', exec_identity='ORG_MANAGER', action='发布调查任务', biz_type='TASK', target_id=3,
         detail='发布调查任务', result='SUCCESS', affected_count=1, fail_count=0, ip='127.0.0.1', created_at='2026-11-15 17:00:00'),
    dict(id=2, operator_id=5, operator_name='baiyang', exec_identity='WORKER', action='提交观察记录', biz_type='OBSERVATION', target_id=7,
         detail='提交观察记录', result='SUCCESS', affected_count=1, fail_count=0, ip='127.0.0.1', created_at='2026-11-18 08:40:00'),
    dict(id=3, operator_id=9, operator_name='wendjuan', exec_identity='EXPERT', action='专家复核', biz_type='VERIFICATION', target_id=2,
         detail='专家复核：确认', result='SUCCESS', affected_count=1, fail_count=0, ip='127.0.0.1', created_at='2026-11-19 14:00:00'),
    dict(id=4, operator_id=4, operator_name='liuqing', exec_identity='ORG_MANAGER', action='成果验收', biz_type='ACCEPTANCE', target_id=4,
         detail='成果验收：通过', result='SUCCESS', affected_count=1, fail_count=0, ip='127.0.0.1', created_at='2026-11-28 16:00:00'),
    dict(id=5, operator_id=1, operator_name='admin', exec_identity='SUPER_ADMIN', action='登录', biz_type='USER', target_id=1,
         detail='登录成功', result='SUCCESS', affected_count=1, fail_count=0, ip='127.0.0.1', created_at='2026-11-30 09:00:00'),
])

with io.open(SQL_PATH, 'w', encoding='utf-8', newline='\n') as f:
    f.write('\n'.join(out) + '\n')

print('SQL written:', SQL_PATH, len(out), 'statements')
print('species:', len(species), 'taxa:', len(taxa), 'relations:', len(REL), 'qa:', len(qa))
print('samples:', len(samples) + len(audio_samples), 'attachments:', len(attachments))
print('media dir:', SEED_DIR)
