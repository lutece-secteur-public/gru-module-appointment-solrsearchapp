/*
 * Copyright (c) 2002-2023, City of Paris
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 *
 *  1. Redistributions of source code must retain the above copyright notice
 *     and the following disclaimer.
 *
 *  2. Redistributions in binary form must reproduce the above copyright notice
 *     and the following disclaimer in the documentation and/or other materials
 *     provided with the distribution.
 *
 *  3. Neither the name of 'Mairie de Paris' nor 'Lutece' nor the names of its
 *     contributors may be used to endorse or promote products derived from
 *     this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 *
 * License 1.0
 */
package fr.paris.lutece.plugins.appointment.modules.solrsearchapp.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.apache.solr.client.solrj.SolrClient;
import org.apache.solr.client.solrj.SolrRequest;
import org.apache.solr.common.SolrException;
import org.apache.solr.common.util.NamedList;
import org.jboss.weld.proxy.WeldClientProxy;
import org.junit.jupiter.api.Test;

import fr.paris.lutece.plugins.search.solr.business.SolrServerService;
import fr.paris.lutece.portal.web.cdi.mvc.Models;
import fr.paris.lutece.portal.web.xpages.XPage;
import fr.paris.lutece.test.LuteceTestCase;
import fr.paris.lutece.test.mocks.MockHttpServletRequest;
import jakarta.enterprise.inject.spi.CDI;

/**
 * A Solr server that answers an error (stopped behind its proxy, in maintenance) gives an unchecked exception: the search page says that the
 * search is unavailable, and the search of the visitor is not written in the logs
 */
public class AppointmentSearchAppSolrErrorTest extends LuteceTestCase
{
    private static final String CANARY = "canary-query";

    @Test
    public void testPageDisplayedWhenSolrAnswersAnError( ) throws Exception
    {
        SolrServerService service = SolrServerService.getInstance( );
        Object target = service instanceof WeldClientProxy ? ( (WeldClientProxy) service ).getMetadata( ).getContextualInstance( ) : service;
        Field field = SolrServerService.class.getDeclaredField( "_solrServer" );
        field.setAccessible( true );
        Object former = field.get( target );
        SearchAppWithoutTemplate app = new SearchAppWithoutTemplate( );
        Field fieldModels = AppointmentSearchApp.class.getDeclaredField( "_models" );
        fieldModels.setAccessible( true );
        fieldModels.set( app, CDI.current( ).select( Models.class ).get( ) );
        List<String> listLogs = new CopyOnWriteArrayList<>( );
        AbstractAppender appender = new AbstractAppender( "AppointmentSearchAppSolrErrorTest", null, null, true, Property.EMPTY_ARRAY )
        {
            @Override
            public void append( LogEvent event )
            {
                listLogs.add( event.getMessage( ).getFormattedMessage( ) + " " + event.getThrown( ) );
            }
        };
        Logger logger = (Logger) LogManager.getLogger( AppointmentSearchApp.class );
        appender.start( );
        logger.addAppender( appender );
        field.set( target, new UnavailableSolrClient( ) );
        try
        {
            MockHttpServletRequest request = new MockHttpServletRequest( );
            request.addParameter( "category", CANARY );
            app.viewSearch( request );
        }
        finally
        {
            field.set( target, former );
            logger.removeAppender( appender );
            appender.stop( );
        }
        assertEquals( List.of( "module.appointment.solrsearchapp.searchUnavailable" ), app._listErrorKeys );
        assertEquals( 1, listLogs.size( ), listLogs.toString( ) );
        assertTrue( listLogs.stream( ).noneMatch( strLog -> strLog.contains( CANARY ) ), listLogs.toString( ) );
    }

    /**
     * The application without its template, whose macros belong to the theme of a site
     */
    private static final class SearchAppWithoutTemplate extends AppointmentSearchApp
    {
        private static final long serialVersionUID = 1L;
        private final List<String> _listErrorKeys = new ArrayList<>( );

        @Override
        protected void addError( String strMessageKey, Locale locale )
        {
            _listErrorKeys.add( strMessageKey );
        }

        @Override
        protected XPage getXPage( String strTemplate, Locale locale )
        {
            return new XPage( );
        }
    }

    /**
     * A Solr server that answers an error page
     */
    private static final class UnavailableSolrClient extends SolrClient
    {
        private static final long serialVersionUID = 1L;

        @Override
        public NamedList<Object> request( SolrRequest<?> request, String strCollection )
        {
            throw new SolrException( SolrException.ErrorCode.SERVICE_UNAVAILABLE, "Error from server: " + CANARY );
        }

        @Override
        public void close( )
        {
            // nothing to close
        }
    }
}
