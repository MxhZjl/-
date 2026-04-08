import re
from datetime import datetime

def get_actual_byte_len(string, encoding='utf-8'):
    """计算字符串的字节长度 (模拟 JS 的 unicodeLen 逻辑)"""
    if not string:
        return 0
    # UTF-8 编码下中文占3字节，与你 JS 中 replace(/[^\x00-\xff]/g, "000") 逻辑一致
    return len(string.encode(encoding))

def check_id_number_valid(id_num):
    """身份证号码严格校验逻辑"""
    id_num = str(id_num).upper()
    if not re.match(r'^\d{15}$|^\d{17}[\dX]$', id_num):
        return False
    
    # 地区校验
    a_city = {"11": "北京", "12": "天津", "13": "河北", "14": "山西", "15": "内蒙古", "21": "辽宁", "22": "吉林", "23": "黑龙江", "31": "上海", "32": "江苏", "33": "浙江", "34": "安徽", "35": "福建", "36": "江西", "37": "山东", "41": "河南", "42": "湖北", "43": "湖南", "44": "广东", "45": "广西", "46": "海南", "50": "重庆", "51": "四川", "52": "贵州", "53": "云南", "54": "西藏", "61": "陕西", "62": "甘肃", "63": "青海", "64": "宁夏", "65": "新疆", "71": "台湾", "81": "香港", "82": "澳门", "91": "国外"}
    if id_num[:2] not in a_city:
        return False

    # 日期与校验码 (18位)
    if len(id_num) == 18:
        try:
            birth_date = datetime.strptime(id_num[6:14], '%Y%m%d')
        except ValueError:
            return False
        
        # 校验码计算
        factors = [7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2]
        check_codes = ['1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2']
        total = sum(int(id_num[i]) * factors[i] for i in range(17))
        if check_codes[total % 11] != id_num[17]:
            return False
    return True

def validate_row(row):
    """单行数据校验主逻辑"""
    error = ""
    cqzt = 1  # 默认成功状态
    long_term_date_str = "2099/12/31"
    
    # --- 1. 获取并初始化字段 (模拟 getString 逻辑) ---
    wsh = str(row.get('CF_WSH', '') or '').strip()
    yj = str(row.get('CF_YJ', '') or '').strip()
    zjlx = str(row.get('CF_XDR_ZJLX', '') or '').strip()
    zjhm = str(row.get('CF_XDR_ZJHM', '') or '').strip()
    xdrmc = str(row.get('CF_XDR_MC', '') or '').strip()
    shxym = str(row.get('CF_XDR_SHXYM', '') or '').strip()

    # --- 2. 相对基础信息核查 ---
    if not xdrmc:
        error += '相对人名称不能为空;'; cqzt = 2
    elif not (2 <= len(xdrmc) <= 4):
        error += '相对人名称(自然人)长度疑似有误;'; cqzt = 2

    if not zjlx:
        error += '相对人证件类型不能为空;'; cqzt = 2

    if not zjhm:
        error += '相对人证件号码不能为空;'; cqzt = 2
    elif zjlx == '身份证' and not check_id_number_valid(zjhm):
        error += '相对人身份证号码校验失败;'; cqzt = 2

    # --- 3. 排除检查 ---
    if shxym:
        error += '自然人数据中不应包含统一社会信用代码;'; cqzt = 2

    # --- 4. 处罚决定书文号校验 ---
    if not wsh:
        error += '处罚决定书文号不能为空;'; cqzt = 2
    else:
        if get_actual_byte_len(wsh) > 64:
            error += '处罚决定书文号长度超过64字节;'; cqzt = 2
        if re.search(r'[立告不]', wsh):
            error += '处罚文书号不能包含立、告、不字;'; cqzt = 2
        if any(x in wsh.lower() for x in ['*', 'test', 'null']):
            error += '处罚文书号包含非法测试字符;'; cqzt = 2

    # --- 5. 处罚依据校验 ---
    actual_byte_len_yj = get_actual_byte_len(yj)
    if not yj:
        error += '处罚依据不能为空;'; cqzt = 2
    elif actual_byte_len_yj > 2048:
        error += f'处罚依据长度超过2048字节(当前:{actual_byte_len_yj});'; cqzt = 2

    # --- 6. 业务分类校验 ---
    sxyzcd = str(row.get('CF_SXYZCDFL', '') or '')
    if not re.match(r'^[123]$', sxyzcd):
        error += '失信严重程度分类需为1,2,3;'; cqzt = 2

    sfjycf = str(row.get('CF_SFJYCF', '') or '')
    if not sfjycf:
        error += '是否简易处罚不能为空;'; cqzt = 2

    # --- 7. 核心日期逻辑校验 ---
    jdrq_val = row.get('CF_JDRQ')
    yxq_val = row.get('CF_YXQ')
    
    if jdrq_val is None:
        error += '处罚决定日期不能为空;'; cqzt = 2
    else:
        # 假设 jdrq_val 是 datetime 对象
        cfjdrq_str = jdrq_val.strftime('%Y/%m/%d')
        if yxq_val is not None:
            cfyxq_str = yxq_val.strftime('%Y/%m/%d')
            if cfyxq_str != long_term_date_str and yxq_val < jdrq_val:
                error += '处罚有效期不能小于处罚决定日期;'; cqzt = 2

    # --- 8. 类别与金额校验 ---
    cflb = str(row.get('CF_CFLB', '') or '')
    if cflb:
        fk_amt = float(row.get('CF_NR_FK') or 0)
        wfff_amt = float(row.get('CF_NR_WFFF') or 0)
        if '罚款' in cflb and fk_amt <= 0:
            error += '处罚类别包含罚款时,金额应大于0;'; cqzt = 2
        if re.search(r'没收违法|没收非法', cflb) and wfff_amt <= 0:
            error += '处罚类别包含没收所得时,金额应大于0;'; cqzt = 2

    return cqzt, error