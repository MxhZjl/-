import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.regex.Pattern;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.text.ParseException;

public class PenaltyDataValidator {

    // ================= 1. 消除魔法数字，定义业务常量 =================
    private static final int NAME_MIN_LEN = 2;
    private static final int NAME_MAX_LEN = 4;
    private static final int WSH_MAX_LEN = 64;
    private static final int YJ_MAX_BYTES = 2048;
    
    // 预处理长期有效的毫秒时间戳 (2099/12/31)
    private static final long LONG_TERM_MILLIS;
    static {
        long tempMillis = 0;
        try {
            tempMillis = new SimpleDateFormat("yyyy/MM/dd").parse("2099/12/31").getTime();
        } catch (ParseException e) {
            // 静态代码块异常处理
        }
        LONG_TERM_MILLIS = tempMillis;
    }

    // ================= 2. 预编译正则表达式 (极大提升性能) =================
    private static final Pattern REG_WSH_EXCLUDE = Pattern.compile("[立告不]");
    // (?i) 代表忽略大小写，替代原 JS 的 .toLowerCase()
    private static final Pattern REG_WSH_TEST = Pattern.compile("(?i)[*]|test|null");
    private static final Pattern REG_SXYZCD = Pattern.compile("^[123]$");
    private static final Pattern REG_CFLB_MS = Pattern.compile("没收违法|没收非法");

    /**
     * 核心校验主方法
     * （这里的 KettleRow 是我模拟的一个对象，代表 Kettle 传进来的当前行数据）
     */
    public void validate(KettleRow row) {
        // Java 拼接字符串的神器：StringBuilder (替代 JS 中的 error += ...)
        StringBuilder errorMsg = new StringBuilder();
        int cqzt = 0;

        // --- 1. 使用统一直连方法获取安全字符串 (防空指针) ---
        String wsh = getSafeStr(row.CF_WSH);
        String yj = getSafeStr(row.CF_YJ);
        String zjlx = getSafeStr(row.CF_XDR_ZJLX);
        String zjhm = getSafeStr(row.CF_XDR_ZJHM);
        String xdrmc = getSafeStr(row.CF_XDR_MC);

        // --- 2. 相对人基础信息校验 ---
        if (xdrmc.isEmpty()) {
            errorMsg.append("相对人名称不能为空;"); cqzt = 2;
        } else if (xdrmc.length() < NAME_MIN_LEN || xdrmc.length() > NAME_MAX_LEN) {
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
            if (getDbLength(wsh) > WSH_MAX_LEN) { 
                errorMsg.append("处罚决定书文号长度超过64字节;"); cqzt = 2; 
            }
            if (REG_WSH_EXCLUDE.matcher(wsh).find()) { 
                errorMsg.append("处罚文书号不能包含立、告、不字;"); cqzt = 2; 
            }
            if (REG_WSH_TEST.matcher(wsh).find()) { 
                errorMsg.append("处罚文书号包含非法测试字符;"); cqzt = 2; 
            }
        }

        // --- 5. 处罚依据校验 (Java 原生优势体现) ---
        if (yj.isEmpty()) {
            errorMsg.append("处罚依据不能为空;"); cqzt = 2;
        } else {
            // Java 直接拿 UTF-8 字节数组算长度，秒杀 JS 的正则替换黑魔法
            int actualByteLen = yj.getBytes(StandardCharsets.UTF_8).length;
            if (actualByteLen > YJ_MAX_BYTES) {
                errorMsg.append("处罚依据长度超过2048字节(当前:").append(actualByteLen).append(");");
                cqzt = 2;
            }
        }

        // --- 6. 业务分类校验 ---
        String sxyzcd = getSafeStr(row.CF_SXYZCDFL);
        if (!REG_SXYZCD.matcher(sxyzcd).matches()) { 
            errorMsg.append("失信严重程度分类需为1,2,3;"); cqzt = 2; 
        }

        String sfjycf = getSafeStr(row.CF_SFJYCF);
        if (sfjycf.isEmpty()) { 
            errorMsg.append("是否简易处罚不能为空;"); cqzt = 2; 
        }

        // --- 7. 核心日期逻辑校验 (时间戳降维打击) ---
        Date cfjdrqObj = row.CF_JDRQ.getDate();
        if (cfjdrqObj == null) {
            errorMsg.append("处罚决定日期不能为空;"); cqzt = 2;
        } else {
            Date cfyxqObj = row.CF_YXQ.getDate();
            if (cfyxqObj != null) {
                long cfjdrqTime = cfjdrqObj.getTime();
                long cfyxqTime = cfyxqObj.getTime();
                // 直接比对长整型时间戳，告别反复 new Date() 和格式化
                if (cfyxqTime != LONG_TERM_MILLIS && cfyxqTime < cfjdrqTime) {
                    errorMsg.append("处罚有效期不能小于处罚决定日期;"); cqzt = 2;
                }
            }
        }

        // --- 8. 类别与金额校验 ---
        String cflb = getSafeStr(row.CF_CFLB);
        if (!cflb.isEmpty()) {
            // 同样增加防空指针处理
            BigDecimal fkAmt = row.CF_NR_FK.getBigNumber() == null ? BigDecimal.ZERO : row.CF_NR_FK.getBigNumber();
            BigDecimal wfffAmt = row.CF_NR_WFFF.getBigNumber() == null ? BigDecimal.ZERO : row.CF_NR_WFFF.getBigNumber();

            // Java 的 BigDecimal 比较大小必须用 compareTo
            if (cflb.contains("罚款") && fkAmt.compareTo(BigDecimal.ZERO) <= 0) { 
                errorMsg.append("处罚类别包含罚款时,金额应大于0;"); cqzt = 2; 
            }
            if (REG_CFLB_MS.matcher(cflb).find() && wfffAmt.compareTo(BigDecimal.ZERO) <= 0) { 
                errorMsg.append("处罚类别包含没收所得时,金额应大于0;"); cqzt = 2; 
            }
        }

        if (cqzt == 0) cqzt = 1;

        // 最终结果输出 (在 Kettle 中通常是 setVariable 或给下一行赋值)
        row.setErrorMsg(errorMsg.toString());
        row.setCqzt(cqzt);
    }

    // ================= 工具方法区 =================

    /**
     * 防空指针获取字符串 (DRY 原则)
     */
    private String getSafeStr(KettleField field) {
        if (field == null || field.getString() == null) {
            return "";
        }
        return field.getString().trim(); // 顺手加个 trim() 去首尾空格，更严谨
    }

    /**
     * 模拟原代码中按字符编码计算长度 (ASCII 算 1，汉字算 2)
     */
    private int getDbLength(String str) {
        if (str == null || str.isEmpty()) return 0;
        int len = 0;
        for (int i = 0; i < str.length(); i++) {
            len += (str.charAt(i) > 127 ? 2 : 1);
        }
        return len;
    }

    /**
     * 身份证校验 (只写结构，具体实现网上有标准的 Java 开源包或方法)
     */
    private boolean checkIdNumberValid(String idCard) {
        if (idCard == null || idCard.length() == 0) return true; // 原逻辑：为空通过（因为非空已在外面校验）
        // ... (此处套用 Java 版的标准二代身份证校验逻辑即可)
        return true; 
    }
}