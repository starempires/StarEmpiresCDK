package com.starempires;

import software.amazon.awscdk.CfnOutput;
import software.amazon.awscdk.Duration;

import software.amazon.awscdk.services.apigateway.BasePathMapping;
import software.amazon.awscdk.services.apigateway.DomainName;
import software.amazon.awscdk.services.apigateway.EndpointType;
import software.amazon.awscdk.services.apigateway.IntegrationOptions;
import software.amazon.awscdk.services.apigateway.IntegrationResponse;
import software.amazon.awscdk.services.apigateway.MethodResponse;
import software.amazon.awscdk.services.apigateway.MockIntegration;
import software.amazon.awscdk.services.apigateway.PassthroughBehavior;
import software.amazon.awscdk.services.apigateway.Resource;
import software.amazon.awscdk.services.apigateway.LambdaIntegration;
import software.amazon.awscdk.services.apigateway.MethodOptions;
import software.amazon.awscdk.services.apigateway.Model;
import software.amazon.awscdk.services.apigateway.RestApi;
import software.amazon.awscdk.services.certificatemanager.Certificate;
import software.amazon.awscdk.services.certificatemanager.CertificateValidation;
import software.amazon.awscdk.services.cognito.AuthFlow;
import software.amazon.awscdk.services.cognito.UserPool;
import software.amazon.awscdk.services.cognito.UserPoolClient;
import software.amazon.awscdk.services.iam.ManagedPolicy;
import software.amazon.awscdk.services.iam.Role;
import software.amazon.awscdk.services.iam.ServicePrincipal;
import software.amazon.awscdk.services.lambda.Code;
import software.amazon.awscdk.services.lambda.Function;
import software.amazon.awscdk.services.lambda.Runtime;
import software.amazon.awscdk.services.route53.ARecord;
import software.amazon.awscdk.services.route53.HostedZone;
import software.amazon.awscdk.services.route53.HostedZoneProviderProps;
import software.amazon.awscdk.services.route53.IHostedZone;
import software.amazon.awscdk.services.route53.RecordTarget;
import software.amazon.awscdk.services.route53.targets.ApiGatewayDomain;
import software.amazon.awscdk.services.s3.Bucket;
import software.constructs.Construct;
import software.amazon.awscdk.Stack;
import software.amazon.awscdk.StackProps;

import java.util.List;
import java.util.Map;

public class StarEmpiresCdkStack extends Stack {
    public StarEmpiresCdkStack(final Construct scope, final String id) {
        this(scope, id, null);
    }

    public StarEmpiresCdkStack(final Construct scope, final String id, final StackProps props) {
        super(scope, id, props);

        // The code that defines your stack goes here

        final String domainName = "api.starempires.com";


        final Bucket sessionsBucket = Bucket.Builder.create(this, "starempires-sessions")
                .bucketName("starempires-sessions")
                .build();

        final Bucket gameDataBucket = Bucket.Builder.create(this, "starempires-gamedata")
                .bucketName("starempires-gamedata")
                .build();

        final Role lambdaRole = Role.Builder.create(this, "LambdaS3FullAccessRole")
                .assumedBy(new ServicePrincipal("lambda.amazonaws.com"))
                .managedPolicies(List.of(
                        ManagedPolicy.fromAwsManagedPolicyName("AmazonS3FullAccess"), // Full S3 access
                        ManagedPolicy.fromAwsManagedPolicyName("service-role/AWSLambdaBasicExecutionRole") // Logs to CloudWatch
                ))
                .build();

        final Function orderParserLambda = Function.Builder.create(this, "StarEmpires-OrderParser")
                .functionName("StarEmpires-OrderParser")
                .runtime(Runtime.JAVA_21)
                .handler("com.starempires.aws.lambda.OrderParserHandler::handleRequest")  // Define handler
                .code(Code.fromAsset("/Users/john/workspace/StarEmpiresUpdater/target/StarEmpiresUpdater-1.0-SNAPSHOT.jar"))  // Path to packaged JAR
                .role(lambdaRole)
                 .memorySize(512)
                .timeout(Duration.seconds(30))
                .build();

        final Function getSessionObjectLambda = Function.Builder.create(this, "StarEmpires-GetSessionObject")
                .functionName("StarEmpires-GetSessionObject")
                .runtime(Runtime.JAVA_21)
                .handler("com.starempires.aws.lambda.GetSessionObjectHandler::handleRequest")  // Define handler
                .code(Code.fromAsset("/Users/john/workspace/StarEmpiresUpdater/target/StarEmpiresUpdater-1.0-SNAPSHOT.jar"))  // Path to packaged JAR
                .role(lambdaRole)
                .memorySize(512)
                .timeout(Duration.seconds(30))
                .build();

        // output Lambda ARN
//        CfnOutput.Builder.create(this, "OrderParserLambdaFunctionArn")
//                .value(orderParserLambda.getFunctionArn())
//                .build();

        sessionsBucket.grantReadWrite(orderParserLambda);

        final UserPool userPool = UserPool.Builder.create(this, "Starempires-UserPool")
                .userPoolName("Starempires-UserPool")
                .selfSignUpEnabled(true)
                .build();

        // Look up the hosted zone in Route 53
        final IHostedZone hostedZone = HostedZone.fromLookup(this, "HostedZone",
                HostedZoneProviderProps.builder()
                        .domainName("starempires.com")  // Change this to your main domain
                        .build());

        // Create an ACM certificate for the custom domain (must be in us-east-1 for API Gateway)
        final Certificate certificate = Certificate.Builder.create(this, "ApiCertificate")
                .domainName(domainName)
                .validation(CertificateValidation.fromDns(hostedZone))
                .build();

        final RestApi api = RestApi.Builder.create(this, "StarEmpiresAPIGateway")
                .restApiName("StarEmpiresAPIGateway")
                .description("Star Empires API Gateway")
                .build();

        // Create a Custom Domain Name for API Gateway
        final DomainName apiCustomDomain = DomainName.Builder.create(this, "CustomDomain")
                .domainName(domainName)
                .certificate(certificate)
                .endpointType(EndpointType.REGIONAL)
                .build();

        // Map the API Gateway deployment to the custom domain
        BasePathMapping.Builder.create(this, "BasePathMapping")
                .domainName(apiCustomDomain)
                .restApi(api)
                .build();

        // Create Route 53 Alias Record to point the domain to API Gateway
        ARecord.Builder.create(this, "ApiGatewayAliasRecord")
                .zone(hostedZone)
                .recordName("api")  // This creates "api.mydomain.com"
                .target(RecordTarget.fromAlias(new ApiGatewayDomain(apiCustomDomain)))
                .build();

        final Resource submitOrdersResource = api.getRoot().addResource("submitOrders");
        submitOrdersResource.addMethod("POST", new LambdaIntegration(orderParserLambda),
                MethodOptions.builder()
                        .requestModels(Map.of("application/json", Model.EMPTY_MODEL)) // Accept JSON
                        .methodResponses(List.of(
                                MethodResponse.builder()
                                        .statusCode("200")
                                        .responseParameters(Map.of(
                                                "method.response.header.Access-Control-Allow-Origin", true,
                                                "method.response.header.Access-Control-Allow-Methods", true,
                                                "method.response.header.Access-Control-Allow-Headers", true
                                        ))
                                        .build()
                        ))
                        .build());
        submitOrdersResource.addMethod("OPTIONS", new MockIntegration(
                IntegrationOptions.builder()
                        .integrationResponses(List.of(
                                IntegrationResponse.builder()
                                        .statusCode("200")
                                        .responseParameters(Map.of(
                                                "method.response.header.Access-Control-Allow-Origin", "'*'",  // Allow all origins
                                                "method.response.header.Access-Control-Allow-Methods", "'OPTIONS,POST,GET'",
                                                "method.response.header.Access-Control-Allow-Headers", "'Content-Type,Authorization'"
                                        ))
                                        .build()
                        ))
                        .passthroughBehavior(PassthroughBehavior.WHEN_NO_MATCH)
                        .requestTemplates(Map.of("application/json", "{ \"statusCode\": 200 }"))
                        .build()
        ), MethodOptions.builder()
                .methodResponses(List.of(
                        MethodResponse.builder()
                                .statusCode("200")
                                .responseParameters(Map.of(
                                        "method.response.header.Access-Control-Allow-Origin", true,
                                        "method.response.header.Access-Control-Allow-Methods", true,
                                        "method.response.header.Access-Control-Allow-Headers", true
                                ))
                                .build()
                ))
                .build());


        final Resource getSessionObjectResource = api.getRoot().addResource("getSessionObject");
        getSessionObjectResource.addMethod("POST", new LambdaIntegration(getSessionObjectLambda),
                MethodOptions.builder()
                        .requestModels(Map.of("application/json", Model.EMPTY_MODEL)) // Accept JSON
                        .methodResponses(List.of(
                                MethodResponse.builder()
                                        .statusCode("200")
                                        .responseParameters(Map.of(
                                                "method.response.header.Access-Control-Allow-Origin", true,
                                                "method.response.header.Access-Control-Allow-Methods", true,
                                                "method.response.header.Access-Control-Allow-Headers", true
                                        ))
                                        .build()
                        ))
                        .build());

        getSessionObjectResource.addMethod("OPTIONS", new MockIntegration(
                IntegrationOptions.builder()
                        .integrationResponses(List.of(
                                IntegrationResponse.builder()
                                        .statusCode("200")
                                        .responseParameters(Map.of(
                                                "method.response.header.Access-Control-Allow-Origin", "'*'",  // Allow all origins
                                                "method.response.header.Access-Control-Allow-Methods", "'OPTIONS,POST,GET'",
                                                "method.response.header.Access-Control-Allow-Headers", "'Content-Type,Authorization'"
                                        ))
                                        .build()
                        ))
                        .passthroughBehavior(PassthroughBehavior.WHEN_NO_MATCH)
                        .requestTemplates(Map.of("application/json", "{ \"statusCode\": 200 }"))
                        .build()
        ), MethodOptions.builder()
                .methodResponses(List.of(
                        MethodResponse.builder()
                                .statusCode("200")
                                .responseParameters(Map.of(
                                        "method.response.header.Access-Control-Allow-Origin", true,
                                        "method.response.header.Access-Control-Allow-Methods", true,
                                        "method.response.header.Access-Control-Allow-Headers", true
                                ))
                                .build()
                ))
                .build());


        CfnOutput.Builder.create(this, "ApiUrl")
                .value(api.getUrl() + "getSessionObject")
                .value(api.getUrl() + "submitOrders")
                .build();


//        createS3Buckets();
//        createLambdas();
    }

    private void createLambdas() {

    }

    private void createS3Buckets() {



    }
}