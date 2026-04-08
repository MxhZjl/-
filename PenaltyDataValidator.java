import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.math.BigDecimal;

public class PenaltyDataValidator {

    // ================== 1. 预编译常量与正则 (性能优化) ==================
    private static final long LONG_TERM_MILLIS;
    static {
        long temp = 0;
        try {
            temp = new SimpleDateFormat("yyyy/MM/dd").parse("2099/12/31").getTime();
        } catch (Exception e) {}
        LONG_TERM_MILLIS = temp;
    }

    private static final Pattern REG_WSH_EXCLUDE = Pattern.compile("[立告不]");
    private static final Pattern REG_WSH_TEST = Pattern.compile("(?i)[*]|test|null");
    private static final Pattern REG_SXYZCD = Pattern.compile("^[123]$");
    private static final Pattern REG_CFLB_MS = Pattern.compile("没收违法|没收非法");

    // 缓存身份证地区码字典
    private static final Map<Integer, String> CITY_MAP = new HashMap<>();
    static {
        int[] codes = {11,12,13,14,15,21,22,23,31,32,33,34,35,36,37,41,42,43,44,45,46,50,51,52,53,54,61,62,63,64,65,71,81,82,91};
        String[] names = {"北京","天津","河北","山西","内蒙古","辽宁","吉林","黑龙江","上海","江苏","浙江","安徽","福建","江西","山东","河南","湖北","湖南","广东","广西","海南","重庆","四川","贵州","云南","西藏","陕西","甘肃","青海","宁夏","新疆","台湾","香港","澳门","国外"};
        for (int i = 0; i < codes.length; i++) CITY_MAP.put(codes[i], names[i]);
    }

    // ================== 2. 核心校验主流程 ==================
    public void validate(KettleRow row) {
        StringBuilder errorMsg = new StringBuilder();
        int cqzt = 0;

        // --- 1. 获取并初始化基础字段 ---
        String wsh = getSafeStr(row.CF_WSH);
        String yj = getSafeStr(row.CF_YJ);
        String zjlx = getSafeStr(row.CF_XDR_ZJLX);
        String zjhm = getSafeStr(row.CF_XDR_ZJHM);
        String xdrmc = getSafeStr(row.CF_XDR_MC);

        int lenWSH = getLength(wsh);

        // --- 2. 相对人基础信息校验 ---
        if (xdrmc.isEmpty()) {
            errorMsg.append("相对人名称不能为空;"); cqzt = 2;
        } else if (xdrmc.length() < 2 || xdrmc.length() > 4) {
            errorMsg.append("相对人名称(自然人)长度疑似有误;"); cqzt = 2;
        }

        if (zjlx.isEmpty()) {
            errorMsg.append("相对人证件类型不能为空;"); cqzt = 2;
        }

        if (zjhm.isEmpty()) {
            errorMsg.append("相对人证件号码不能为空;"); cqzt = 2;
        } else if ("身份证".equals(zjlx) && !checkIdNumberValid(zjhm)) {
            errorMsg.append("相对人身份证号码校验失败;"); cqzt = 2;
        }

        // --- 3. 排除性校验 ---
        String shxym = getSafeStr(row.CF_XDR_SHXYM);
        if (!shxym.isEmpty()) {
            errorMsg.append("自然人数据中不应包含统一社会信用代码;"); cqzt = 2;
        }

        // --- 4. 处罚决定书文号校验 ---
        if (wsh.isEmpty()) {
            errorMsg.append("处罚决定书文号不能为空;"); cqzt = 2;
        } else {
            if (lenWSH > 64) { errorMsg.append("处罚决定书文号长度超过64字节;"); cqzt = 2; }
            if (REG_WSH_EXCLUDE.matcher(wsh).find()) { errorMsg.append("处罚文书号不能包含立、告、不字;"); cqzt = 2; }
            if (REG_WSH_TEST.matcher(wsh).find()) { errorMsg.append("处罚文书号包含非法测试字符;"); cqzt = 2; }
        }

        // --- 5. 处罚依据校验 ---
        if (yj.isEmpty()) {
            errorMsg.append("处罚依据不能为空;"); cqzt = 2;
        } else {
            // Java 原生计算真实字节长度 (UTF-8 编码)
            int actualByteLen = yj.getBytes(StandardCharsets.UTF_8).length;
            if (actualByteLen > 2048) {
                errorMsg.append("处罚依据长度超过2048字节(当前:").append(actualByteLen).append(");");
                cqzt = 2;
            }
        }

        // --- 6. 业务分类校验 ---
        String sxyzcd = getSafeStr(row.CF_SXYZCDFL);
        if (!REG_SXYZCD.matcher(sxyzcd).matches()) { errorMsg.append("失信严重程度分类需为1,2,3;"); cqzt = 2; }

        String sfjycf = getSafeStr(row.CF_SFJYCF);
        if (sfjycf.isEmpty()) { errorMsg.append("是否简易处罚不能为空;"); cqzt = 2; }

        // --- 7. 核心日期逻辑校验 ---
        if (row.CF_JDRQ == null || row.CF_JDRQ.getDate() == null) {
            errorMsg.append("处罚决定日期不能为空;"); cqzt = 2;
        } else {
            long cfjdrqTime = row.CF_JDRQ.getDate().getTime();
            if (row.CF_YXQ != null && row.CF_YXQ.getDate() != null) {
                long cfyxqTime = row.CF_YXQ.getDate().getTime();
                if (cfyxqTime != LONG_TERM_MILLIS && cfyxqTime < cfjdrqTime) {
                    errorMsg.append("处罚有效期不能小于处罚决定日期;"); cqzt = 2;
                }
            }
        }

        // --- 8. 类别与金额校验 ---
        String cflb = getSafeStr(row.CF_CFLB);
        if (!cflb.isEmpty()) {
            BigDecimal fkAmt = (row.CF_NR_FK == null || row.CF_NR_FK.getBigNumber() == null) ? BigDecimal.ZERO : row.CF_NR_FK.getBigNumber();
            BigDecimal wfffAmt = (row.CF_NR_WFFF == null || row.CF_NR_WFFF.getBigNumber() == null) ? BigDecimal.ZERO : row.CF_NR_WFFF.getBigNumber();

            if (cflb.contains("罚款") && fkAmt.compareTo(BigDecimal.ZERO) <= 0) {
                errorMsg.append("处罚类别包含罚款时,金额应大于0;"); cqzt = 2;
            }
            if (REG_CFLB_MS.matcher(cflb).find() && wfffAmt.compareTo(BigDecimal.ZERO) <= 0) {
                errorMsg.append("处罚类别包含没收所得时,金额应大于0;"); cqzt = 2;
            }
        }

        if (cqzt == 0) cqzt = 1;

        // 输出结果
        row.setErrorMsg(errorMsg.toString());
        row.setCqzt(cqzt);
    }


    // ================== 3. 工具函数区 (完美还原) ==================

    private String getSafeStr(KettleField field) {
        if (field == null || field.getString() == null) return "";
        return field.getString().trim();
    }

    private int getLength(String str) {
        if (str == null || str.isEmpty()) return 0;
        int len = 0;
        for (int i = 0; i < str.length(); i++) {
            len += (str.charAt(i) > 127 ? 2 : 1);
        }
        return len;
    }

    // 新身份证校验逻辑
    private boolean checkIdNumberValid(String idcard) {
        if (idcard == null) return true;
        String num = idcard.toUpperCase();
        int len = num.length();
        if (len == 0) return true;

        if (!Pattern.compile("(^\\d{15}$)|(^\\d{17}([0-9]|X)$)").matcher(num).find()) {
            return false;
        }

        int cityCode = Integer.parseInt(num.substring(0, 2));
        if (!CITY_MAP.containsKey(cityCode)) {
            return false;
        }

        if (len == 15) {
            Matcher m = Pattern.compile("^(\\d{6})(\\d{2})(\\d{2})(\\d{2})(\\d{3})$").matcher(num);
            if (m.find()) {
                return isValidDate("19" + m.group(2), m.group(3), m.group(4));
            }
        }

        if (len == 18) {
            Matcher m = Pattern.compile("^(\\d{6})(\\d{4})(\\d{2})(\\d{2})(\\d{3})([0-9]|X)$").matcher(num);
            if (m.find()) {
                if (!isValidDate(m.group(2), m.group(3), m.group(4))) {
                    return false;
                } else {
                    int[] arrInt = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};
                    char[] arrCh = {'1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'};
                    int nTemp = 0;
                    for (int i = 0; i < 17; i++) {
                        nTemp += Integer.parseInt(num.substring(i, i + 1)) * arrInt[i];
                    }
                    if (arrCh[nTemp % 11] != num.charAt(17)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    // 补充 isValidDate 函数，开启 Java 的严格日期校验
    private boolean isValidDate(String y, String m, String d) {
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
            sdf.setLenient(false); // 拒绝容忍 2月30日 这样的错误日期
            sdf.parse(y + "-" + m + "-" + d);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // 社会信用代码校验逻辑
    public boolean checkSocialCreditCode(String code) {
        if (code == null || code.length() != 18) return false;
        String cStr = code.toUpperCase();
        String str = "0123456789ABCDEFGHJKLMNPQRTUWXY";
        int total = 0;
        int[] weightedFactors = {1, 3, 9, 27, 19, 26, 16, 17, 20, 29, 25, 13, 8, 24, 10, 30, 28};
        
        for (int i = 0; i < 17; i++) {
            int index = str.indexOf(cStr.charAt(i));
            if (index == -1) return false;
            total += index * weightedFactors[i];
        }
        
        int logicCheckCode = (31 - total % 31) % 31;
        return str.charAt(logicCheckCode) == cStr.charAt(17);
    }
}

// ==========================================================
// 下面是模拟 Kettle 引擎环境的类，方便你在本地跑通上面的代码
// ==========================================================
class KettleRow {
    KettleField CF_WSH, CF_YJ, CF_XDR_ZJLX, CF_XDR_ZJHM, CF_XDR_MC, CF_XDR_SHXYM, CF_SXYZCDFL, CF_SFJYCF, CF_CFLB;
    KettleField CF_JDRQ, CF_YXQ, CF_NR_FK, CF_NR_WFFF;
    
    private String errorMsg;
    private int cqzt;

    public void setErrorMsg(String msg) { this.errorMsg = msg; }
    public void setCqzt(int cqzt) { this.cqzt = cqzt; }
}

class KettleField {
    private String stringValue;
    private Date dateValue;
    private BigDecimal bigNumberValue;

    public String getString() { return stringValue; }
    public Date getDate() { return dateValue; }
    public BigDecimal getBigNumber() { return bigNumberValue; }
}