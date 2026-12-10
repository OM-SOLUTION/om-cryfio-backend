package com.omcryfio.authentication.session;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.omcryfio.common.exception.ApiException;
import com.omcryfio.common.exception.ErrorCode;
import org.springframework.stereotype.Component;

import java.math.BigInteger;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECFieldFp;
import java.security.spec.ECPoint;
import java.text.ParseException;

@Component
public class DevicePublicKeyValidator {
    public String validate(String publicJwk){
        if(publicJwk == null || publicJwk.isBlank() || publicJwk.length() > 1024){
            throw invalidKey();
        }
        try {
            ECKey key = ECKey.parse(publicJwk);
            if (!Curve.P_256.equals(key.getCurve()) || key.isPrivate()) {
                throw invalidKey();
            }

            if (key.getX().decode().length != 32 || key.getY().decode().length != 32) {
                throw invalidKey();
            }

            ECPublicKey publicKey = key.toECPublicKey();

            if (!isOnCurve(publicKey)) {
                throw invalidKey();
            }

            // Store only the public key fields needed by the application.
            return new ECKey.Builder(Curve.P_256, key.getX(), key.getY())
                    .build()
                    .toJSONString();
        } catch (ParseException | JOSEException | IllegalArgumentException exception){
            throw invalidKey();
        }

    }
    private boolean isOnCurve(ECPublicKey key){
        if(!(key.getParams().getCurve().getField() instanceof ECFieldFp field)){
            return false;
        }
        ECPoint point = key.getW();
        if(point == null || ECPoint.POINT_INFINITY.equals(point)){
            return false;
        }
        BigInteger x = point.getAffineX();
        BigInteger y = point.getAffineY();
        BigInteger p = field.getP();
        if(
                x == null || y == null ||
                x.signum() < 0 ||x.compareTo(p) >= 0 ||
                y.signum() < 0 ||y.compareTo(p) >= 0

        ){
            return false;
        }
        BigInteger a = key.getParams().getCurve().getA();
        BigInteger b = key.getParams().getCurve().getB();
        BigInteger left = y.modPow(BigInteger.TWO, p);
        BigInteger right = x.modPow(BigInteger.valueOf(3), p)
                .add(a.multiply(x))
                .add(b)
                .mod(p);

        return left.equals(right);
    }
    private ApiException invalidKey(){
        return new ApiException(ErrorCode.INVALID_REQUEST,"Invalid device public key");
    }
}
